package com.tgwgroup.MiRearScreenSwitcher;

/** Recovery must never focus a similarly named task or a task on the main screen. */
public final class RearChargeTaskTest {
    public static void main(String[] args) {
        TaskSnapshot snapshot = TaskSnapshot.parse(
                "RootTask id=10 displayId=0\n  taskId=10: sample.app/.Charge visible=true\n"
                + "RootTask id=20 displayId=1\n  taskId=20: sample.app/.Charge visible=false\n"
                + "RootTask id=30 displayId=1\n  taskId=30: sample.app/.Main visible=true\n");
        if (snapshot.reusableRearTask("sample.app/.Charge").id != 20)
            throw new AssertionError("must reuse the hidden rear task, never the main-display match");
        if (snapshot.reusableRearTask("other.app/.Charge") != null)
            throw new AssertionError("must match the complete component");
        snapshot.tasks.removeIf(t -> t.id == 20);
        if (snapshot.reusableRearTask("sample.app/.Charge") != null)
            throw new AssertionError("missing rear task is not recoverable by moving the main task");
        System.out.println("PASS: 3 rear task identity assertions");
    }
}
