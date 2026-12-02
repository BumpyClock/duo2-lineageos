import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

class Build { static String HARDWARE = "surfaceduo2"; }
class Handler {}
class HandlerExecutor { HandlerExecutor(Handler handler) {} }
class UserHandle { static final int USER_CURRENT = -2; }
class Context {
    DeviceStateManager states = new DeviceStateManager();
    <T> T getSystemService(Class<T> cls) { return cls.cast(states); }
    Object getContentResolver() { return this; }
}
class DeviceState {
    static final int PROPERTY_FOLDABLE_HARDWARE_CONFIGURATION_FOLD_IN_CLOSED = 1;
    final boolean physicalClosed, virtualClosed;
    DeviceState(boolean physicalClosed, boolean virtualClosed) {
        this.physicalClosed = physicalClosed;
        this.virtualClosed = virtualClosed;
    }
    DeviceState getConfiguration() { return this; }
    Set<Integer> getPhysicalProperties() { return physicalClosed ? Set.of(1) : Set.of(); }
}
class DeviceStateManager {
    Consumer<DeviceState> callback;
    void registerCallback(HandlerExecutor executor, Consumer<DeviceState> c) { callback = c; }
    void state(boolean physical, boolean virtual) { callback.accept(new DeviceState(physical, virtual)); }
}
class Settings {
    static class Secure {
        static Integer action;
        static int getIntForUser(Object resolver, String key, int def, int user) {
            if (!key.equals("double_tap_power_gesture") || user != UserHandle.USER_CURRENT) {
                throw new AssertionError("wrong setting or user");
            }
            return action == null ? def : action;
        }
    }
}
public class ClosedPowerFixture {
    static int toggles, checks;
    static void check(boolean result, String step) { checks++; if (!result) throw new AssertionError(step); }
    public static void main(String[] args) {
        Context cx = new Context();
        BooleanSupplier action = DuoClosedPowerGesture.create(cx, new Handler(), () -> toggles++);
        check(!action.getAsBoolean(), "initial unknown posture preserves camera policy");
        for (boolean physical : new boolean[]{false, true}) {
            for (boolean virtual : new boolean[]{false, true}) {
                cx.states.state(physical, virtual);
                for (Integer choice : new Integer[]{null, 0, 1, 2, 999}) {
                    Settings.Secure.action = choice;
                    int before = toggles;
                    boolean expected = physical && (choice == null || choice == 2);
                    check(action.getAsBoolean() == expected, "dispatch by physical state and setting");
                    check(toggles == before + (expected ? 1 : 0), "exactly one torch per gesture");
                }
            }
        }
        cx.states = null;
        check(!DuoClosedPowerGesture.create(cx, new Handler(), () -> toggles++).getAsBoolean(),
                "missing hardware leaves camera policy in charge");
        Build.HARDWARE = "other"; cx.states = new DeviceStateManager();
        check(!DuoClosedPowerGesture.create(cx, new Handler(), () -> toggles++).getAsBoolean()
                && cx.states.callback == null, "other hardware untouched");
        System.out.println(checks + " cases passed");
    }
}
