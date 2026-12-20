package link.botwmcs.ltsxcore.client.chat;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.io.IOException;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.util.Util;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import static link.botwmcs.ltsxcore.client.chat.LtsxChatComponent.Channel.*;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.Commands.argument;

/** Standalone development fixture. No world startup or replay without the Gradle runClient flag. */
public final class ChatDemo implements ClientModInitializer {
    static final String SAVE = "LTSX-Chat-Lab";
    static final Metrics METRICS = new Metrics();
    private static volatile FlashSettings flashes = FlashSettings.DEFAULT;
    private boolean launched;
    private int ready;
    private final DemoChecks checks = Boolean.getBoolean("ltsx.capture") ? new DemoChecks() : null;

    @Override public void onInitializeClient() {
        flashes = FlashSettings.load();
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            if (environment != Commands.CommandSelection.INTEGRATED) return;
            dispatcher.register(literal("ltsx")
                .executes(ctx -> reply(ctx.getSource(), "可用子命令  core / assistant / system"))
                .then(literal("core")
                    .executes(ctx -> reply(ctx.getSource(), "核心已启用"))
                    .then(literal("metrics").executes(ctx -> reply(ctx.getSource(), METRICS.summary())))
                    .then(literal("status").executes(ctx -> onClient(mc ->
                            status(chat(mc), "聊天组件已加载")))))
                .then(literal("assistant")
                    .executes(ctx -> reply(ctx.getSource(), "输入 /ltsx assistant requests 查看卡片，alerts 查看分级提醒"))
                    .then(literal("flashes")
                        .executes(ctx -> describeFlashes(ctx.getSource()))
                        .then(argument("urgent", IntegerArgumentType.integer(0))
                            .then(argument("critical", IntegerArgumentType.integer(0)).executes(ctx -> {
                                FlashSettings next = new FlashSettings(
                                        IntegerArgumentType.getInteger(ctx, "urgent"),
                                        IntegerArgumentType.getInteger(ctx, "critical"));
                                try {
                                    next.save();
                                    flashes = next;
                                    return describeFlashes(ctx.getSource());
                                } catch (IOException e) {
                                    ctx.getSource().sendFailure(Component.literal("保存提醒次数失败"));
                                    return 0;
                                }
                            }))))
                    .then(literal("requests").executes(ctx -> onClient(ChatDemo::requests)))
                    .then(literal("alerts").executes(ctx -> onClient(mc -> alerts(chat(mc), flashes)))))
                .then(literal("system")
                    .executes(ctx -> reply(ctx.getSource(), METRICS.summary()))));
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level != null && mc.player != null) METRICS.sample(mc);
            if (Boolean.getBoolean("ltsx.demo")) tickDemo(mc);
        });
    }

    static LtsxChatComponent chat(Minecraft mc) {
        return (LtsxChatComponent) mc.gui.getChat();
    }

    private static int onClient(Consumer<Minecraft> action) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (mc.level != null && mc.player != null && mc.hasSingleplayerServer()) action.accept(mc);
        });
        return 1;
    }

    static void requests(Minecraft mc) {
        var chat = chat(mc);
        chat.addRequest(RequestCard.teleport("Hwei"));
        chat.addRequest(RequestCard.trade("Hwei", mc.player.getName().getString(), 500));
    }

    private static void status(LtsxChatComponent chat, String message) {
        chat.addSample(SYSTEM, Component.literal("[系统] " + message), Highlight.solid(ChatFormatting.DARK_AQUA));
    }

    static void alerts(LtsxChatComponent chat, FlashSettings settings) {
        long now = Util.getMillis();
        status(chat, "北站信号设备已上线");
        chat.addSample(SYSTEM, Component.literal("[系统] 北站备用电源只剩 10%"),
                Highlight.reminder(ChatFormatting.YELLOW, settings.urgent(), now));
        chat.addSample(GROUP, Component.literal("[求救] <Kai> 我困在北站矿井，谁能来帮忙？"),
                Highlight.reminder(ChatFormatting.DARK_RED, settings.critical(), now));
    }

    private static int describeFlashes(CommandSourceStack source) {
        return reply(source, "系统告警 " + flashes.urgent() + " 次，玩家求救 " + flashes.critical() + " 次。0 表示常亮。");
    }

    private static int reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal("[LTSX] " + text), false);
        return 1;
    }

    private void tickDemo(Minecraft mc) {
        if (!launched && mc.screen instanceof TitleScreen title && mc.getOverlay() == null) {
            launched = true;
            var flows = mc.createWorldOpenFlows();
            if (mc.getLevelSource().levelExists(SAVE)) {
                flows.openWorld(SAVE, () -> mc.setScreen(title));
            } else {
                var settings = new LevelSettings(SAVE, GameType.CREATIVE,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false),
                        true, WorldDataConfiguration.DEFAULT);
                flows.createFreshLevel(SAVE, settings, new WorldOptions(12345L, false, false),
                        WorldPresets::createNormalWorldDimensions, title);
            }
            return;
        }
        if (!launched || !mc.hasSingleplayerServer() || mc.player == null || mc.level == null
                || mc.getOverlay() != null) return;
        if (ready < 40) {
            if (mc.screen != null || ++ready < 40) return;
            seed(chat(mc));
            if (checks == null) {
                requests(mc);
                alerts(chat(mc), flashes);
            }
            mc.openChatScreen(ChatComponent.ChatMethod.MESSAGE);
            if (mc.screen instanceof LtsxChatScreen screen) screen.insertText("", true);
        }
        if (checks != null) checks.tick(mc);
    }

    private static void seed(LtsxChatComponent chat) {
        String[] lines = {
            "Kai|我们先把南站的轨道接起来。", "Yun|我在仓库整理材料。", "Mori|北站的地基好了。",
            "系统|北站区块已加载", "Yun|带点火把过来吧。", "Kai|马上到。", "Mori|东边的信号接好了。",
            "Kai|有人带了红石吗？", "Yun|箱子里还有两组。", "Mori|看到了，我顺路带过去。",
            "系统|Kai 到达了北站", "Kai|站台的灯装好了。", "Mori|我在桥头等你。",
            "Yun|西边还有一段没铺完。", "Mori|缺什么材料？", "Kai|再来十二个铁锭就够。",
            "Yun|仓库的铁锭补上了。", "Kai|收到，准备试车。", "系统|世界已保存",
            "Mori|北站这边信号正常。", "Yun|我去检查下一段。", "Kai|一起走吧。"
        };
        for (int i = 0; i < lines.length; i++) {
            int split = lines[i].indexOf('|');
            String who = lines[i].substring(0, split);
            String body = lines[i].substring(split + 1);
            var channel = who.equals("系统") ? SYSTEM : who.equals("Yun") ? GROUP : CHAT;
            var name = channel == SYSTEM ? "[系统] " : "<" + who + "> ";
            chat.addSample(channel, Component.literal(name + body));
        }
    }
}
