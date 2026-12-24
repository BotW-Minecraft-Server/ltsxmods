package link.botwmcs.ltsxcore.accessory;

import link.botwmcs.ltsxcore.api.management.Counter;
import link.botwmcs.ltsxcore.api.management.Gauge;
import link.botwmcs.ltsxcore.api.management.ModuleManagement;

final class AccessoryMetrics {
    private final ModuleManagement reports;
    private final Gauge registered, slots, equipped, active;
    private final Counter equips, unequips, rejections, ticks, nanos, errors;
    private final long definitions, layouts;
    private int worn, enabled;

    AccessoryMetrics(ModuleManagement reports, long definitions, long layouts) {
        this.reports = reports;
        this.definitions = definitions;
        this.layouts = layouts;
        registered = reports.gauge("accessory.registered", "种");
        slots = reports.gauge("accessory.slots", "种");
        equipped = reports.gauge("accessory.equipped", "件");
        active = reports.gauge("accessory.active", "件");
        equips = reports.counter("accessory.equips_total", "次");
        unequips = reports.counter("accessory.unequips_total", "次");
        rejections = reports.counter("accessory.rejections_total", "次");
        ticks = reports.counter("accessory.ticks_total", "次");
        nanos = reports.counter("accessory.tick_nanos_total", "ns");
        errors = reports.counter("accessory.errors_total", "次");
    }

    void publish() {
        reports.set(registered, definitions);
        reports.set(slots, layouts);
        reports.set(equipped, worn);
        reports.set(active, enabled);
    }

    void change(int count, int effects) { worn += count; enabled += effects; }
    void equip() { reports.add(equips, 1); }
    void unequip() { reports.add(unequips, 1); }
    void reject() { reports.add(rejections, 1); }
    void error() { reports.add(errors, 1); }
    void tick(long duration) {
        reports.add(ticks, 1);
        reports.add(nanos, Math.max(0, duration));
    }
}
