package link.botwmcs.ltsxcore.api.accessory;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import org.slf4j.LoggerFactory;

/** 进程级 Fabric 通知。只在初始化时订阅，回调在服务器线程执行，恢复装备不重发穿戴通知。 */
public final class AccessoryEvents {
    private AccessoryEvents() {}

    @FunctionalInterface public interface Listener { void changed(AccessoryContext context); }

    public static final Event<Listener> EQUIPPED = event();
    public static final Event<Listener> UNEQUIPPED = event();
    public static final Event<Listener> BROKEN = event();
    public static final Event<Listener> ACTIVATION_CHANGED = event();

    private static Event<Listener> event() {
        return EventFactory.createArrayBacked(Listener.class, listeners -> context -> {
            for (var listener : listeners) {
                try {
                    listener.changed(context);
                } catch (RuntimeException error) {
                    LoggerFactory.getLogger("ltsxcore/accessory").warn("Listener failed for {} ({})",
                            context.slot().id(), error.getClass().getName());
                }
            }
        });
    }
}
