package android.graphics;

public class DashPathEffect extends PathEffect { public DashPathEffect(float[] intervals, float phase) { skia = io.github.humbleui.skija.PathEffect.makeDash(intervals, phase); } }
