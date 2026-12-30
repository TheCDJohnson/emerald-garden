package android.view;

public interface WindowInsetsController { int BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2; void setSystemBarsBehavior(int b); int getSystemBarsBehavior(); void hide(int t); void show(int t); }
