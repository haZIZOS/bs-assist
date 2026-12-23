package com.thresh.bsassist;

/** Shared toggles. Written by the overlay, read by the capture loop. */
public final class Cfg {
    public static volatile boolean aim = false;
    public static volatile boolean dodge = false;
    public static volatile boolean fire = false;
    public static volatile float fov = 0.55f;
    public static volatile float aggro = 0.35f;

    private Cfg() {}
}
