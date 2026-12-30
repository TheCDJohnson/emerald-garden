package android.app;

import android.view.*;

/** For a second display, which there never is here. */
public class Presentation extends Dialog { private final Display d; public Presentation(android.content.Context c, Display d) { super(c); this.d = d; } public Display getDisplay() { return d; } @Override public void show() { throw new WindowManager.InvalidDisplayException(); } }
