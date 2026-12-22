AudioSwitch is included from https://github.com/davidliu/audioswitch at 89582c47c9a04c62f90aa5e57251af4800a62c9a for LiveKit Android 2.17.1. The upstream JitPack artifact is excluded to avoid duplicate classes. See LICENSE.txt for Apache 2.0 terms.

Only the main Kotlin sources are included. AbstractAudioSwitch uses the short commit identifier in place of the upstream generated BuildConfig version. BluetoothScoJob uses the AndroidX VisibleForTesting constant explicitly. Keep the packaged license in app/src/main/assets/licenses when updating.

BluetoothDeviceWrapperImpl and BluetoothHeadsetManager handle revoked Bluetooth permissions by falling back to an unnamed or disconnected device. The headset connection callback skips device-name logging.
