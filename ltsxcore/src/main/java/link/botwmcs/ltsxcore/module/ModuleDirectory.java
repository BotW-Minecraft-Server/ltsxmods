package link.botwmcs.ltsxcore.module;

import link.botwmcs.ltsxcore.LtsxCore;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 由一轮开服的 ModuleSession 在服务器线程维护。只保存元数据、状态和计时。 */
final class ModuleDirectory {
    enum Type { CORE, MANAGED, NATIVE }
    enum State { LOADED, STARTING, READY, RUNNING, STOPPING, STOPPED, FAILED }

    record Metadata(String id, String name, String version, List<String> dependencies, Type type) {
        Metadata {
            dependencies = List.copyOf(dependencies);
        }
    }

    /** 原生模组没有回调耗时。核心的 startupTime 为整轮准备时间。 */
    record ModuleDescription(Metadata metadata, State state, Optional<Duration> startupTime,
                             Optional<Duration> readyTime, Optional<String> failureStage) {}

    private static final class Row {
        final Metadata metadata;
        State state = State.LOADED;
        Duration startupTime;
        Duration readyTime;
        String failureStage;

        Row(Metadata metadata) {
            this.metadata = metadata;
        }

        ModuleDescription describe() {
            return new ModuleDescription(metadata, state, Optional.ofNullable(startupTime),
                    Optional.ofNullable(readyTime), Optional.ofNullable(failureStage));
        }
    }

    private final long preparingSince = System.nanoTime();
    private final Map<String, Row> rows = new LinkedHashMap<>();

    ModuleDirectory(List<Metadata> inventory) {
        for (var mod : inventory) rows.put(mod.id(), new Row(mod));
        starting(LtsxCore.MOD_ID);
    }

    void starting(String id) {
        rows.get(id).state = State.STARTING;
    }

    void started(String id, long elapsedNanos) {
        rows.get(id).startupTime = Duration.ofNanos(elapsedNanos);
    }

    void ready(String id, long elapsedNanos) {
        var row = rows.get(id);
        row.readyTime = Duration.ofNanos(elapsedNanos);
        row.state = State.READY;
    }

    void running() {
        started(LtsxCore.MOD_ID, System.nanoTime() - preparingSince);
        for (var row : rows.values()) {
            if (row.metadata.type() == Type.CORE || row.state == State.READY) row.state = State.RUNNING;
        }
    }

    void failed(String id, String stage) {
        var row = rows.get(id);
        row.state = State.FAILED;
        row.failureStage = stage;
    }

    void stopping() {
        for (var row : rows.values()) {
            if (row.state == State.STARTING || row.state == State.READY || row.state == State.RUNNING) {
                row.state = State.STOPPING;
            }
        }
    }

    void stopped(String id) {
        var row = rows.get(id);
        if (row.state != State.FAILED) row.state = State.STOPPED;
    }

    int size() {
        return rows.size();
    }

    List<ModuleDescription> descriptions() {
        return rows.values().stream().map(Row::describe).toList();
    }

    void clear() {
        rows.clear();
    }
}
