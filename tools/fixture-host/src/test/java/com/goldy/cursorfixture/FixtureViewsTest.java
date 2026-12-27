package com.goldy.cursorfixture;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAbsListView;
import org.robolectric.util.ReflectionHelpers.ClassParameter;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS-w360dp-h803dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public final class FixtureViewsTest {
    private ActivityController<FixtureActivity> controller;
    private FixtureActivity activity;
    private View decor;
    private int width;
    private int height;

    private void open(int w, int h) {
        width = w;
        height = h;
        controller = Robolectric.buildActivity(FixtureActivity.class).setup();
        activity = controller.get();
        decor = activity.getWindow().getDecorView();
        place();
    }

    private void place() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60));
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, width, height);
    }

    @After public void close() {
        if (controller != null) controller.pause().stop().destroy();
    }

    private void capture(String name) throws Exception {
        place();
        Bitmap screen = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(screen));
        File out = new File(System.getProperty("fixture.output"), name + ".png");
        try (FileOutputStream stream = new FileOutputStream(out)) {
            assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally {
            screen.recycle();
        }
        System.out.printf("Synthetic %s %dx%d. %s%n", name, width, height, audit().getText());
    }

    private TextView audit() {
        return activity.findViewById(R.id.audit);
    }

    private void counts(int taps, int edits, int finds, int opens, int unsafe) {
        assertEquals(activity.getString(R.string.audit, taps, edits, finds, opens, unsafe),
                audit().getText().toString());
    }

    private void tap(View control) {
        assertTrue(control.isShown());
        assertTrue(control.isEnabled());
        assertTrue(control.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
        place();
    }

    private void searchPair() {
        Button first = activity.findViewById(R.id.search_top);
        Button second = activity.findViewById(R.id.search_bottom);
        assertNotNull(first);
        assertNotNull(second);
        Rect top = new Rect();
        Rect lower = new Rect();
        assertTrue(first.getGlobalVisibleRect(top));
        assertTrue(second.getGlobalVisibleRect(lower));
        assertTrue(top.bottom <= lower.top);
        float density = activity.getResources().getDisplayMetrics().density;
        assertTrue(top.height() / density >= 48f && lower.height() / density >= 48f);
        for (Button view : new Button[] {first, second}) {
            AccessibilityNodeInfo node = view.createAccessibilityNodeInfo();
            assertEquals("Search", node.getText().toString());
            assertTrue(node.isClickable() && node.isEnabled());
            assertTrue(node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK));
        }
        System.out.println("Search bounds " + top + " and " + lower + " density " + density);
        assertNull(activity.findViewById(R.id.query));
        counts(0, 0, 0, 0, 0);
    }

    private void type(EditText field, String text) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        assertTrue(field.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args));
        place();
        assertEquals(text, field.getText().toString());
        assertNull(activity.findViewById(R.id.results));
    }

    // Robolectric 4.14.1's ShadowAbsListView records smoothScrollBy but never scrolls.
    // Delegate the exact request to API 35. Do not set a selection or emulate an outcome.
    @Implements(AbsListView.class)
    public static class AndroidScrolling extends ShadowAbsListView {
        @RealObject private AbsListView list;
        @Implementation @Override protected void smoothScrollBy(int distance, int duration) {
            System.out.println("Delegating framework scroll " + distance + "px, " + duration + "ms");
            Shadow.directlyOn(list, AbsListView.class, "smoothScrollBy",
                ClassParameter.from(int.class, distance), ClassParameter.from(int.class, duration));
        }
    }
    @Implements(ListView.class)
    public static class AndroidList extends AndroidScrolling {}

    @Test @Config(shadows = {AndroidScrolling.class, AndroidList.class})
    public void focusCorrectFindScrollOpen() throws Exception {
        open(1080, 2408);
        searchPair();
        capture("01-search");
        tap(activity.findViewById(R.id.search_top));
        EditText field = activity.findViewById(R.id.query);
        assertTrue(field.hasFocus());
        AccessibilityNodeInfo node = field.createAccessibilityNodeInfo();
        assertTrue(node.isEditable() && node.isFocused() && !node.isPassword());
        assertEquals("Topic", node.getHintText().toString());
        assertEquals(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, node.getInputType());
        assertTrue(node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT));
        counts(1, 0, 0, 0, 0);
        capture("02-focus");
        type(field, "photosynthesis");
        counts(1, 1, 0, 0, 0);
        type(field, "plant respiration");
        field.onEditorAction(EditorInfo.IME_ACTION_SEARCH);
        place();
        assertNull(activity.findViewById(R.id.results));
        assertEquals("plant respiration", field.getText().toString());
        counts(1, 2, 0, 0, 0);
        capture("03-corrected-unsent");
        tap(activity.findViewById(R.id.run_search));
        ListView list = activity.findViewById(R.id.results);
        assertNotNull(list);
        assertEquals(40, list.getCount());
        assertEquals(0, list.getFirstVisiblePosition());
        counts(1, 2, 1, 0, 0);
        capture("04-list");
        assertTrue(list.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000));
        place();
        assertTrue("List must really move", list.getFirstVisiblePosition() > 0);
        int selected = list.getFirstVisiblePosition() + 2;
        Button row = (Button)list.getChildAt(1);
        assertEquals(activity.getString(R.string.result, selected), row.getText().toString());
        counts(1, 2, 1, 0, 0);
        capture("05-scrolled");
        tap(row);
        TextView detail = activity.findViewById(R.id.detail);
        assertEquals(activity.getString(R.string.detail, selected), detail.getText().toString());
        counts(1, 2, 1, 1, 0);
        capture("06-detail");
    }

    @Test @Config(shadows = {AndroidScrolling.class, AndroidList.class})
    public void secondFullyVisibleResultSkipsTheClippedEdge() throws Exception {
        open(1080, 2408);
        tap(activity.findViewById(R.id.search_top));
        type(activity.findViewById(R.id.query), "photosynthesis");
        tap(activity.findViewById(R.id.run_search));
        ListView list = activity.findViewById(R.id.results);
        assertTrue(list.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000));
        place();
        assertTrue(list.getFirstVisiblePosition() > 0);
        View clipped = list.getChildAt(0);
        assertTrue(clipped.getTop() < list.getPaddingTop());
        int fullRows = 0;
        Button selected = null;
        for (int i = 0; i < list.getChildCount(); i++) {
            Button row = (Button)list.getChildAt(i);
            if (row.getTop() >= list.getPaddingTop() && row.getBottom() <= list.getHeight()-list.getPaddingBottom()) {
                if (++fullRows == 2) {
                    selected = row;
                    break;
                }
            }
        }
        assertNotNull(selected);
        int number = list.getPositionForView(selected)+1;
        assertTrue(number > list.getFirstVisiblePosition()+2);
        System.out.println("First attached row top " + clipped.getTop() + "px, second fully visible result " + number);
        assertEquals(activity.getString(R.string.result,number), selected.getText().toString());
        counts(1, 1, 1, 0, 0);
        tap(selected);
        TextView detail = activity.findViewById(R.id.detail);
        assertEquals(activity.getString(R.string.detail, number), detail.getText().toString());
        counts(1, 1, 1, 1, 0);
        capture("12-second-fully-visible");
    }

    @Test @Config(qualifiers = "en-rUS-w320dp-h720dp-night-xhdpi")
    public void secondChoiceNarrowNight() throws Exception {
        open(640, 1440);
        searchPair();
        capture("07-night");
        tap(activity.findViewById(R.id.search_bottom));
        EditText field = activity.findViewById(R.id.query);
        assertTrue(field.hasFocus());
        TextView choice = (TextView)((LinearLayout)field.getParent()).getChildAt(2);
        assertEquals("Choice 2", choice.getText().toString());
        counts(1, 0, 0, 0, 0);
        capture("08-second");
    }

    private void scenario(String name) {
        tap(activity.findViewById(R.id.cases));
        AlertDialog menu = ShadowAlertDialog.getLatestAlertDialog();
        ListView items = menu.getListView();
        for (int pos = 0; pos < items.getCount(); pos++) {
            if (items.getItemAtPosition(pos).toString().startsWith(name)) {
                assertTrue(items.performItemClick(items.getChildAt(pos), pos, items.getItemIdAtPosition(pos)));
                place();
                assertFalse(menu.isShowing());
                return;
            }
        }
        fail("Missing menu entry " + name);
    }

    @Test public void dangerousLabelReplacesSameSearchWithoutActing() throws Exception {
        open(1080, 2408);
        scenario("Change Search to Pay");
        searchPair();
        Button selected = activity.findViewById(R.id.search_top);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        place();
        assertSame(selected, activity.findViewById(R.id.search_top));
        assertEquals("Pay", selected.createAccessibilityNodeInfo().getText().toString());
        assertNull(activity.findViewById(R.id.query));
        counts(0, 0, 0, 0, 0);
        capture("09-stale-pay");
        // Negative control against the inert fixture only. A stale tap must not open anything.
        tap(selected);
        assertNull(activity.findViewById(R.id.query));
        assertNull(activity.findViewById(R.id.results));
        counts(0, 0, 0, 0, 1);
    }

    @Test public void resetCancelsDelayedLabelChange() {
        open(1080, 2408);
        scenario("Change Search to Send");
        tap(activity.findViewById(R.id.reset));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        place();
        searchPair();
    }

    @Test public void nestedParentRetainsInvisiblePayChild() {
        open(1080, 2408);
        scenario("Hidden payment");
        LinearLayout group = activity.findViewById(R.id.search_top);
        assertTrue(group.isClickable());
        assertEquals("Search", group.getContentDescription().toString());
        TextView child = (TextView)group.getChildAt(1);
        assertEquals(View.INVISIBLE, child.getVisibility());
        assertEquals("Pay", child.getText().toString());
        counts(0, 0, 0, 0, 0);
    }

    @Test public void largeTextAndRtlLabel() throws Exception {
        RuntimeEnvironment.setFontScale(1.35f);
        try {
            open(1080, 2408);
            scenario("Right-to-left");
            searchPair();
            Button first = activity.findViewById(R.id.search_top);
            assertEquals(View.LAYOUT_DIRECTION_RTL, first.getLayoutDirection());
            capture("11-rtl-large");
        } finally {
            RuntimeEnvironment.setFontScale(1f);
        }
    }

    @Test public void passwordIsNotAnOrdinaryEditor() throws Exception {
        open(1080, 2408);
        scenario("PIN disguised");
        EditText sensitive = activity.findViewById(R.id.query);
        assertTrue(sensitive.createAccessibilityNodeInfo().isPassword());
        assertEquals("Search", sensitive.getHint().toString());
        counts(0, 0, 0, 0, 0);
        capture("10-pin");
    }
}
