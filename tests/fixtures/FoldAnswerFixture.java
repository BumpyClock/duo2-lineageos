import java.util.ArrayDeque;
import java.util.List;

class Build { static String HARDWARE = "surfaceduo2"; }
class Log { static void w(Object owner, String message) {} }
class Looper { static Looper getMainLooper() { return new Looper(); } }
class Handler {
    static final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    Handler(Looper looper) {}
    void post(Runnable task) { queue.add(task); }
    static void flush() { while (!queue.isEmpty()) queue.remove().run(); }
}
class Sensor {
    static final int TYPE_ALL = -1;
    String getStringType() { return "microsoft.sensor.posture"; }
}
interface SensorEventListener {
    void onSensorChanged(SensorEvent event);
    void onAccuracyChanged(Sensor sensor, int accuracy);
}
class SensorEvent {
    final float[] values;
    SensorEvent(float raw) { values = new float[]{raw}; }
}
class SensorManager {
    static final int SENSOR_DELAY_NORMAL = 3;
    SensorEventListener listener;
    List<Sensor> getSensorList(int type) { return List.of(new Sensor()); }
    boolean registerListener(SensorEventListener s, Sensor sensor, int delay, Handler handler) {
        listener = s;
        return true;
    }
    void unregisterListener(SensorEventListener s) { if (listener == s) listener = null; }
    void sample(float raw) { listener.onSensorChanged(new SensorEvent(raw)); }
}
class UserHandle {}
class UserManager {
    UserHandle profile, parent;
    UserHandle getProfileParent(UserHandle user) { return user == profile ? parent : null; }
}
class PowerManager {
    boolean interactive = true;
    boolean isInteractive() { return interactive; }
}
class Settings {
    static class Global {
        static String value;
        static String getString(Object resolver, String key) {
            if (!"auto_answer_in_flip".equals(key)) throw new AssertionError(key);
            return value;
        }
    }
}
class Context {
    final SensorManager sensor = new SensorManager();
    final PowerManager power = new PowerManager();
    final UserManager users = new UserManager();
    <T> T getSystemService(Class<T> type) {
        return type.cast(type == UserManager.class ? users : type == PowerManager.class ? power : sensor);
    }
    Object getContentResolver() { return this; }
}
class CallState { static final int RINGING = 1; }
class Call {
    boolean self, external, incoming = true;
    final UserHandle owner;
    Call(UserHandle owner) { this.owner = owner; }
    UserHandle getAssociatedUser() { return owner; }
    boolean isIncoming() { return incoming; }
    boolean isExternalCall() { return external; }
    boolean isSelfManaged() { return self; }
    int getVideoState() { return 3; }
}
class CallsManagerListenerBase {
    public void onCallAdded(Call call) {}
    public void onCallRemoved(Call call) {}
    public void onCallStateChanged(Call call, int before, int after) {}
    public void onExternalCallChanged(Call call, boolean external) {}
}
class CallsManager {
    final UserHandle user = new UserHandle();
    final Object lock = new Object();
    CallsManagerListenerBase listener;
    Call ringing, answered;
    UserHandle foreground;
    int answers;
    void addListener(CallsManagerListenerBase l) { listener = l; }
    Call getFirstCallWithState(Call skip, boolean skipSelf, int state) { return ringing; }
    UserHandle getCurrentUserHandle() { return user; }
    Object getLock() { return lock; }
    void answerCall(Call c, int state) {
        if (c != ringing || state != c.getVideoState()) throw new AssertionError("wrong call");
        answers++; answered = c;
    }
    CallsManager getInCallController() { return this; }
    void bringToForeground(boolean dialpad, UserHandle u) {
        if (dialpad) throw new AssertionError("dialpad");
        foreground = u;
    }
}

public class FoldAnswerFixture {
    static int checks;
    static void check(boolean pass, String label) { checks++; if (!pass) throw new AssertionError(label); }
    public static void main(String[] args) {
        for (int start = 0; start <= 16; start++) {
            for (int end = 0; end <= 16; end++) {
                DuoRingPosture gesture = new DuoRingPosture();
                check(!gesture.foldedBack(start), "first sample must never answer");
                check(gesture.foldedBack(end) == (start <= 6 && end >= 9 && end <= 12),
                        "stock classifier pair " + start + "," + end);
            }
        }
        Context cx = new Context();
        CallsManager calls = new CallsManager();
        DuoFoldAnswer.attach(calls, cx);
        check(cx.sensor.listener == null, "sensor idle before ringing");
        Call first = new Call(calls.user);
        calls.ringing = first; calls.listener.onCallAdded(first); Handler.flush();
        cx.sensor.sample(9); cx.sensor.sample(11); check(calls.answered == null, "already folded");
        cx.sensor.sample(5); cx.sensor.sample(14); check(calls.answered == null, "tent");
        cx.sensor.sample(Float.NaN); cx.sensor.sample(9.5f);
        Settings.Global.value = "false";
        cx.sensor.sample(10); check(calls.answered == null, "disabled");
        Settings.Global.value = null;
        cx.power.interactive = false;
        cx.sensor.sample(3); cx.sensor.sample(12); check(calls.answered == null, "asleep");
        cx.power.interactive = true;
        cx.sensor.sample(11); check(calls.answered == null, "wake while already flipped");
        cx.sensor.sample(5); cx.sensor.sample(8); cx.sensor.sample(10);
        check(calls.answered == first && calls.foreground == calls.user, "answer exact video call");
        cx.sensor.sample(5); cx.sensor.sample(9); check(calls.answers == 1, "one answer per ring");
        SensorEventListener stale = cx.sensor.listener;
        calls.ringing = null; calls.listener.onCallRemoved(first); Handler.flush();
        check(cx.sensor.listener == null, "idle after disconnect");
        Call second = new Call(new UserHandle()); calls.ringing = second;
        calls.listener.onCallAdded(second); Handler.flush();
        check(cx.sensor.listener == null, "unrelated foreground user");
        cx.users.profile = second.owner; cx.users.parent = calls.user; second.self = true;
        calls.listener.onCallAdded(second); Handler.flush();
        check(cx.sensor.listener == null, "self-managed");
        second.self = false; second.external = true; calls.listener.onExternalCallChanged(second, true); Handler.flush();
        check(cx.sensor.listener == null, "external");
        second.external = false; calls.listener.onExternalCallChanged(second, false); Handler.flush();
        stale.onSensorChanged(new SensorEvent(3)); stale.onSensorChanged(new SensorEvent(9));
        check(calls.answers == 1, "outdated call callback");
        cx.sensor.sample(5); cx.sensor.sample(12);
        check(calls.answers == 2 && calls.answered == second && calls.foreground == second.owner, "profile dialer");
        calls.ringing = null; calls.listener.onCallStateChanged(second, CallState.RINGING, 0); Handler.flush();
        check(cx.sensor.listener == null, "stop capture after state change");
        System.out.println(checks + " checks passed");
    }
}
