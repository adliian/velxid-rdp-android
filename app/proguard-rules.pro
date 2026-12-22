# Keep JNI callbacks invoked from native libvelxrdp.so
-keep class id.velx.rdp.nativebridge.VelxRdpEngine {
    *;
}
-keep interface id.velx.rdp.nativebridge.VelxRdpEngine$Listener {
    *;
}
-keep class * implements id.velx.rdp.nativebridge.VelxRdpEngine$Listener {
    public void on*(...);
}
