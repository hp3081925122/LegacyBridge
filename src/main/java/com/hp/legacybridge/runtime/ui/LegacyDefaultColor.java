package com.hp.legacybridge.runtime.ui;

public abstract class LegacyDefaultColor implements LegacyVertex {
    protected boolean defaultColorSet;
    protected int defaultR = 255, defaultG = 255, defaultB = 255, defaultA = 255;
    @Override public void defaultColor(int r,int g,int b,int a) {
        defaultR = r; defaultG = g; defaultB = b; defaultA = a;
        defaultColorSet = true;
    }
    @Override public void unsetDefaultColor() { defaultColorSet = false; }
}