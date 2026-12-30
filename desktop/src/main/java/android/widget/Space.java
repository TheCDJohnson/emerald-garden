package android.widget;

/** Unlike a plain view, it takes only the room it needs. */
public class Space extends android.view.View {
    public Space(android.content.Context c) { super(c); }
    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), w), resolveSize(getSuggestedMinimumHeight(), h)); }
}
