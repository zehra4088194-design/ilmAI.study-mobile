package com.twilio.audioswitch.android

import android.bluetooth.BluetoothDevice

internal const val DEFAULT_DEVICE_NAME = "Bluetooth"

internal data class BluetoothDeviceWrapperImpl(
    val device: BluetoothDevice,
    override val name: String = try { device.name ?: DEFAULT_DEVICE_NAME } catch (_: SecurityException) { DEFAULT_DEVICE_NAME },
    override val deviceClass: Int? = try { device.bluetoothClass?.deviceClass } catch (_: SecurityException) { null }
) : BluetoothDeviceWrapper
