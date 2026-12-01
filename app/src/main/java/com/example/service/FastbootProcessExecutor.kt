package com.example.service

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

enum class FastbootExecutionType(val label: String) {
  NATIVE_PROCESS("Native Binary Process"),
  ROOT_PROCESS("Root Shell Process"),
  SHIZUKU_PROCESS("Shizuku Elevated Process"),
  USB_HARDWARE("USB OTG Hardware Driver"),
  EMULATED("Emulated Driver")
}

data class FastbootExecutionResult(
  val isSuccess: Boolean,
  val exitCode: Int,
  val output: String,
  val error: String = "",
  val executionType: FastbootExecutionType = FastbootExecutionType.NATIVE_PROCESS,
  val binaryPathUsed: String? = null
) {
  val combinedOutput: String
    get() = when {
      output.isNotBlank() && error.isNotBlank() -> "$output\n$error".trim()
      output.isNotBlank() -> output.trim()
      error.isNotBlank() -> error.trim()
      else -> if (isSuccess) "OKAY [Finished]" else "FAILED"
    }
}

/**
 * Robust execution wrapper for Fastboot binaries on Android.
 *
 * Responsibilities:
 * 1. Environment Path Resolution:
 *    - Scans application internal bin directories, native library directories,
 *      Termux environments, and common system/custom ROM binary paths.
 *    - Injects a complete PATH and LD_LIBRARY_PATH environment into ProcessBuilder.
 *
 * 2. Proper Command-Line Argument Passing:
 *    - Tokenizes command strings into discrete argument lists respecting quotes
 *      and escape characters.
 *    - Invokes native processes via ProcessBuilder with individual argv arguments,
 *      preventing argument corruption.
 *
 * 3. Fallback Escalation:
 *    - If direct native execution lacks root or USB permissions, attempts Shizuku
 *      or Root elevation with the same configured environment.
 */
class FastbootProcessExecutor(private val context: Context) {

  companion object {
    private const val TAG = "FastbootProcessExecutor"
    private const val DEFAULT_TIMEOUT_SECONDS = 30L

    private val SYSTEM_BIN_DIRS = listOf(
      "/sbin",
      "/system/bin",
      "/system/xbin",
      "/vendor/bin",
      "/product/bin",
      "/apex/com.android.runtime/bin",
      "/data/local/tmp",
      "/data/adb/magisk",
      "/data/adb/ksu/bin",
      "/data/adb/ap/bin",
      "/data/data/com.termux/files/usr/bin"
    )

    private val SYSTEM_LIB_DIRS = listOf(
      "/system/lib64",
      "/system/lib",
      "/vendor/lib64",
      "/vendor/lib",
      "/product/lib64",
      "/product/lib",
      "/apex/com.android.runtime/lib64",
      "/apex/com.android.runtime/lib",
      "/data/data/com.termux/files/usr/lib"
    )
  }

  val appBinDir: File by lazy {
    File(context.filesDir, "bin").apply { if (!exists()) mkdirs() }
  }

  /**
   * Discovers any installed or packaged fastboot binary executable.
   */
  fun findFastbootBinary(): File? {
    // 1. Check application's internal bin directory
    val localBin = File(appBinDir, "fastboot")
    if (localBin.exists() && localBin.canExecute()) {
      return localBin
    }

    // 2. Check nativeLibraryDir (sometimes packaged as libfastboot.so)
    val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)
    val libFastboot = File(nativeLibDir, "libfastboot.so")
    if (libFastboot.exists() && libFastboot.canExecute()) {
      return libFastboot
    }
    val binInLib = File(nativeLibDir, "fastboot")
    if (binInLib.exists() && binInLib.canExecute()) {
      return binInLib
    }

    // 3. Check system and custom binary paths
    for (dir in SYSTEM_BIN_DIRS) {
      val candidate = File(dir, "fastboot")
      if (candidate.exists()) {
        return candidate
      }
    }

    return null
  }

  /**
   * Constructs an inclusive PATH environment variable incorporating application bin dirs,
   * Termux, and system binary paths.
   */
  fun buildEnvironmentPath(): String {
    val paths = mutableListOf<String>()

    // Prioritize app bin directory and native library directory
    paths.add(appBinDir.absolutePath)
    paths.add(context.applicationInfo.nativeLibraryDir)

    // Add standard and custom system binary paths
    paths.addAll(SYSTEM_BIN_DIRS)

    // Append existing system PATH
    val existingPath = System.getenv("PATH")
    if (!existingPath.isNullOrBlank()) {
      paths.addAll(existingPath.split(":").filter { it.isNotBlank() })
    }

    return paths.distinct().joinToString(":")
  }

  /**
   * Constructs LD_LIBRARY_PATH environment variable for native fastboot dependencies.
   */
  fun buildEnvironmentLdLibraryPath(): String {
    val paths = mutableListOf<String>()

    // Native app library dir
    paths.add(context.applicationInfo.nativeLibraryDir)

    // Standard system library dirs
    paths.addAll(SYSTEM_LIB_DIRS)

    // Append existing LD_LIBRARY_PATH
    val existingLd = System.getenv("LD_LIBRARY_PATH")
    if (!existingLd.isNullOrBlank()) {
      paths.addAll(existingLd.split(":").filter { it.isNotBlank() })
    }

    return paths.distinct().joinToString(":")
  }

  /**
   * Splits a raw command line string into separate arguments, respecting single and double quotes.
   * e.g. `fastboot flash boot "/sdcard/my boot.img"` -> `["fastboot", "flash", "boot", "/sdcard/my boot.img"]`
   */
  fun tokenizeCommandLine(cmdLine: String): List<String> {
    val tokens = mutableListOf<String>()
    val currentToken = StringBuilder()
    var inDoubleQuote = false
    var inSingleQuote = false
    var i = 0

    while (i < cmdLine.length) {
      val c = cmdLine[i]
      when {
        c == '\\' && i + 1 < cmdLine.length && inDoubleQuote -> {
          // Escaped character inside double quotes
          currentToken.append(cmdLine[++i])
        }
        c == '"' && !inSingleQuote -> {
          inDoubleQuote = !inDoubleQuote
        }
        c == '\'' && !inDoubleQuote -> {
          inSingleQuote = !inSingleQuote
        }
        c.isWhitespace() && !inDoubleQuote && !inSingleQuote -> {
          if (currentToken.isNotEmpty()) {
            tokens.add(currentToken.toString())
            currentToken.clear()
          }
        }
        else -> {
          currentToken.append(c)
        }
      }
      i++
    }

    if (currentToken.isNotEmpty()) {
      tokens.add(currentToken.toString())
    }

    return tokens
  }

  /**
   * Prepares process environment map with all essential variables for Android CLI binaries.
   */
  fun configureEnvironment(env: MutableMap<String, String>) {
    env["PATH"] = buildEnvironmentPath()
    env["LD_LIBRARY_PATH"] = buildEnvironmentLdLibraryPath()
    env["TMPDIR"] = context.cacheDir.absolutePath
    env["ANDROID_DATA"] = System.getenv("ANDROID_DATA") ?: "/data"
    env["ANDROID_ROOT"] = System.getenv("ANDROID_ROOT") ?: "/system"
    env["HOME"] = context.filesDir.absolutePath
  }

  /**
   * Executes a fastboot command using a native binary process if available.
   *
   * @param rawCommandLine Full command line, e.g. "fastboot devices" or "fastboot reboot"
   * @param workingDir Working directory for the process (defaults to app filesDir)
   * @param timeoutSeconds Max execution time in seconds
   */
  suspend fun executeNative(
    rawCommandLine: String,
    workingDir: File = context.filesDir,
    timeoutSeconds: Long = DEFAULT_TIMEOUT_SECONDS
  ): Result<FastbootExecutionResult> = withContext(Dispatchers.IO) {
    val tokens = tokenizeCommandLine(rawCommandLine)
    if (tokens.isEmpty()) {
      return@withContext Result.failure(IllegalArgumentException("Perintah kosong"))
    }

    // Strip leading "fastboot" or "fasboot" token if present, as we will replace it with the binary path
    val args = if (tokens[0].equals("fastboot", ignoreCase = true) ||
      tokens[0].equals("fasboot", ignoreCase = true) ||
      tokens[0].equals("fb", ignoreCase = true)
    ) {
      tokens.subList(1, tokens.size)
    } else {
      tokens
    }

    val binaryFile = findFastbootBinary()

    // If native binary is not found on the filesystem, we notify that native process cannot be spawned
    if (binaryFile == null) {
      Log.d(TAG, "Fastboot native binary not found on device filesystem. PATH=${buildEnvironmentPath()}")
      return@withContext Result.failure(
        NoSuchFileException(
          file = File("fastboot"),
          reason = "Fastboot binary not found in PATH or app directory"
        )
      )
    }

    // Build process command list: [binaryPath, arg1, arg2, ...]
    val commandList = mutableListOf<String>().apply {
      add(binaryFile.absolutePath)
      addAll(args)
    }

    Log.i(TAG, "Spawning native fastboot process: ${commandList.joinToString(" ")}")

    try {
      val processBuilder = ProcessBuilder(commandList).apply {
        directory(workingDir)
        configureEnvironment(environment())
      }

      val process = processBuilder.start()

      val stdout = process.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
      val stderr = process.errorStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }

      val exited = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
      if (!exited) {
        process.destroyForcibly()
        return@withContext Result.failure(
          Exception("Fastboot process timed out after $timeoutSeconds seconds")
        )
      }

      val exitCode = process.exitValue()
      val isSuccess = exitCode == 0 || stdout.contains("OKAY") || stderr.contains("OKAY")

      Result.success(
        FastbootExecutionResult(
          isSuccess = isSuccess,
          exitCode = exitCode,
          output = stdout.trim(),
          error = stderr.trim(),
          executionType = FastbootExecutionType.NATIVE_PROCESS,
          binaryPathUsed = binaryFile.absolutePath
        )
      )
    } catch (e: Exception) {
      Log.e(TAG, "Failed to spawn native fastboot process", e)
      Result.failure(e)
    }
  }

  /**
   * Executes via Root or Shizuku shell with full PATH and LD_LIBRARY_PATH exported.
   */
  suspend fun executeElevated(
    rawCommandLine: String,
    useRoot: Boolean = true
  ): Result<FastbootExecutionResult> = withContext(Dispatchers.IO) {
    val tokens = tokenizeCommandLine(rawCommandLine)
    if (tokens.isEmpty()) {
      return@withContext Result.failure(IllegalArgumentException("Perintah kosong"))
    }

    val pathEnv = buildEnvironmentPath()
    val ldEnv = buildEnvironmentLdLibraryPath()

    // Safely quote arguments
    val escapedArgs = tokens.joinToString(" ") { token ->
      if (token.contains(" ") || token.contains("\"")) {
        "\"" + token.replace("\"", "\\\"") + "\""
      } else {
        token
      }
    }

    val shellScript = "export PATH=\"$pathEnv\":\$PATH; export LD_LIBRARY_PATH=\"$ldEnv\":\$LD_LIBRARY_PATH; $escapedArgs"

    val shellCmd = if (useRoot) {
      arrayOf("su", "-c", shellScript)
    } else {
      arrayOf("sh", "-c", shellScript)
    }

    try {
      val process = Runtime.getRuntime().exec(shellCmd)
      val stdout = process.inputStream.bufferedReader().use { it.readText() }
      val stderr = process.errorStream.bufferedReader().use { it.readText() }
      val exitCode = process.waitFor()

      val isSuccess = exitCode == 0 || stdout.contains("OKAY") || stderr.contains("OKAY")
      Result.success(
        FastbootExecutionResult(
          isSuccess = isSuccess,
          exitCode = exitCode,
          output = stdout.trim(),
          error = stderr.trim(),
          executionType = if (useRoot) FastbootExecutionType.ROOT_PROCESS else FastbootExecutionType.NATIVE_PROCESS
        )
      )
    } catch (e: Exception) {
      Result.failure(e)
    }
  }
}
