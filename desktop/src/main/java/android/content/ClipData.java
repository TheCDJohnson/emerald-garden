package android.content;

import android.net.Uri;
import java.util.*;

public class ClipData {
    public static class Item { private final CharSequence text; private final Uri uri; public Item(CharSequence t) { text = t; uri = null; } public Item(Uri u) { uri = u; text = null; } public CharSequence getText() { return text; } public Uri getUri() { return uri; } }
    private final List<Item> items = new ArrayList<>();
    public ClipData() { }
    public static ClipData newPlainText(CharSequence label, CharSequence text) { ClipData c = new ClipData(); c.items.add(new Item(text)); return c; }
    public void addItem(Item i) { items.add(i); }
    public int getItemCount() { return items.size(); }
    public Item getItemAt(int i) { return items.get(i); }
}
