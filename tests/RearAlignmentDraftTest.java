package com.tgwgroup.MiRearScreenSwitcher;

import java.util.HashMap;
import java.util.Map;

import static com.tgwgroup.MiRearScreenSwitcher.RearAlignmentDraft.Target.*;
import static com.tgwgroup.MiRearScreenSwitcher.RearAlignmentLayout.KEY_HEIGHT;
import static com.tgwgroup.MiRearScreenSwitcher.RearAlignmentLayout.KEY_WIDTH;

public final class RearAlignmentDraftTest {
    private static int assertions;

    private static void check(boolean condition, String description) {
        assertions++;
        if (!condition) throw new AssertionError(description);
    }

    private static void controlBounds() {
        // The right arrow and Apply extend to the edges of the 544 x 500 button board.
        for (String model : new String[]{"25098PN5AC", "Xiaomi 17 Pro"}) {
            RearAlignmentLayout board = RearAlignmentLayout.fit(model, 904, 572, 284, 0, 0, 904, 572);
            check(board.x >= 284 + 34 && board.y >= 0, model + " clears lens and top edge");
            check(board.scale >= 0.85f, model + " retains usable button sizes");
            check(board.x + KEY_WIDTH * board.scale <= 842 - 12 + 0.01f, model + " clears Back gesture");
            check(board.y + KEY_HEIGHT * board.scale <= 488 - 12 + 0.01f, model + " clears Home gesture");
        }

        RearAlignmentLayout inset = RearAlignmentLayout.fit("25098PN5AC", 904, 572, 284, 371, 62, 808, 443);
        check(inset.scale > 0 && inset.x >= 370.99f && inset.y >= 61.99f, "respect inset left and top");
        check(inset.x + KEY_WIDTH * inset.scale <= 808.01f && inset.y + KEY_HEIGHT * inset.scale <= 443.01f,
                "respect tighter mandatory gesture bounds");

        RearAlignmentLayout other = RearAlignmentLayout.fit("Xiaomi 17 Pro Max", 904, 572, 284, 0, 0, 904, 572);
        check(Math.abs(other.scale - 1) < 0.001f && Math.abs(other.x - 319) < 0.5f
                && Math.abs(other.y - 36) < 0.5f, "same resolution on another model retains original layout");
    }

    public static void main(String[] args) {
        controlBounds();
        Map<String, Integer> defaults = RearCameraRingGeometry.preview();
        Map<String, Integer> saved = new HashMap<>(defaults);
        saved.put("upperX", 153);
        RearAlignmentDraft editor = new RearAlignmentDraft(defaults, saved);
        check(editor.target() == BOTH && editor.x() == 0 && editor.y() == 0, "open on linked movement");
        editor.move(-1, 1);
        check(editor.get("upperX") == 152 && editor.get("lowerX") == 146, "move both from saved geometry");
        check(editor.get("upperY") == 145 && editor.get("lowerY") == 426, "down is positive on rear panel");
        check(editor.x() == -1 && editor.y() == 1, "report the linked adjustment");
        editor.resize(1);
        check(editor.get("lowerRingRadius") == 136 && editor.get("upperRingRadius") == 138, "no linked resize");
        editor.select(UPPER);
        check(editor.x() == 2 && editor.y() == 1, "report individual offset relative to device default");
        editor.move(1, 0);
        editor.resize(-1);
        check(editor.radius() == 137 && editor.get("upperX") == 153, "upper lens fine tune");
        check(editor.get("lowerX") == 146 && editor.get("lowerRingRadius") == 136, "lower lens untouched");
        editor.select(LOWER);
        editor.resize(1);
        editor.move(0, 1);
        Map<String, Integer> applied = editor.snapshot();
        check(applied.equals(RearCameraRingGeometry.validate(defaults, applied)), "snapshot can go to save");
        editor.reset();
        check(editor.radius() == 136 && editor.y() == 0 && editor.x() == 0, "single reset");
        check(editor.get("upperRingRadius") == 137 && editor.get("upperY") == 145, "other lens retained");
        check(applied.get("lowerRingRadius") == 137 && applied.get("lowerY") == 427, "saved snapshot is isolated");
        check(defaults.get("upperX") == 150 && saved.get("upperX") == 153 && saved.get("upperY") == 144,
                "edits do not mutate settings or defaults");
        editor.select(BOTH);
        editor.reset();
        check(editor.snapshot().equals(defaults), "reset all restores device geometry");
        editor.move(-999, -999);
        check(editor.x() == -147 && editor.y() == -144, "clamp at nearest top and left edges");
        editor.move(999, 999);
        check(editor.get("upperX") == 904 && editor.get("lowerY") == 572, "clamp at nearest right and bottom edges");
        check(editor.get("upperX") - editor.get("lowerX") == 3 &&
                editor.get("lowerY") - editor.get("upperY") == 281, "linked spacing preserved");
        editor.select(LOWER);
        editor.resize(-999);
        check(editor.radius() == 12, "minimum radius");
        editor.resize(999);
        check(editor.radius() == 286, "maximum radius");
        Map<String, Integer> max = RearCameraRingGeometry.defaults("Xiaomi 17 Pro Max", 976, 596);
        RearAlignmentDraft another = new RearAlignmentDraft(max, max);
        another.select(UPPER);
        another.resize(999);
        check(another.radius() == 298, "radius limit uses the actual panel");
        another.reset();
        check(another.snapshot().equals(max), "reset uses the actual profile");
        System.out.println("PASS: " + assertions + " rear alignment assertions");
    }
}
