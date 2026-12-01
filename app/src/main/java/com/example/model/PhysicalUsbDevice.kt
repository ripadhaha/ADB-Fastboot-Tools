package com.example.model

data class PhysicalUsbDevice(
  val deviceName: String,
  val vendorId: Int,
  val productId: Int,
  val manufacturerName: String?,
  val productName: String?,
  val serialNumber: String?,
  val interfaceCount: Int,
  val isAdbCompatible: Boolean,
  val isFastbootCompatible: Boolean,
  val hasPermission: Boolean
)
