package dev.reenchanted;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.commands.SharedSuggestionProvider;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class ReEnchanted implements ModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("reenchanted");
    private Roulette roulette;

    @Override
    public void onInitialize() {
        var abilities = controls;
        abilities.register();
        Combat.register();
        Adaptive.register();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            Path file = FabricLoader.getInstance().getConfigDir().resolve("reenchanted.json");
            RouletteConfig config;
            try {
                config = RouletteConfig.load(file);
            } catch (IOException ex) {
                LOG.warn("Usando os padrões sem sobrescrever o arquivo de configuração", ex);
                config = RouletteConfig.DEFAULT;
            }
            roulette = new Roulette(server, file, config);
            LOG.info("Re-Enchanted iniciado. Intervalo de {} s.", config.intervalSeconds());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            abilities.clear();
            if (roulette != null) roulette.close();
            roulette = null;
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> roulette.join(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            abilities.leave(handler.player);
            roulette.leave(handler.player);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            roulette.tick();
            controls.tick(server);
            if (!server.isPaused()) server.getPlayerList().getPlayers().forEach(Passives::tick);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> register(dispatcher));
    }

    private final ActiveAbilities controls = new ActiveAbilities();

    private static boolean canManage(CommandSourceStack source) {
        if (Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(source)) return true;
        var player = source.getPlayer();
        return player != null && source.getServer().isSingleplayerOwner(player.nameAndId());
    }

    private int status(CommandSourceStack source) {
        source.sendSuccess(roulette::status, false);
        return 1;
    }

    private void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("reenchanted")
                .executes(c -> status(c.getSource()))
                .then(literal("status").executes(c -> status(c.getSource())))
                .then(literal("history").executes(c -> roulette.history(c.getSource().getPlayerOrException())))
                .then(literal("cycle").executes(c -> controls.cycle(c.getSource().getPlayerOrException())))
                .then(literal("jump").executes(c -> Adaptive.jump(c.getSource().getPlayerOrException())))
                .then(literal("dash").then(argument("direcao", IntegerArgumentType.integer(0, 3))
                        .executes(c -> controls.bootDash(c.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(c, "direcao")))))
                .then(literal("info").executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    Guide.describe(p.getMainHandItem(), p::sendSystemMessage);
                    return 1;
                }))
                .then(literal("clear").requires(ReEnchanted::canManage).executes(c ->
                        roulette.edit(c.getSource().getPlayerOrException(), null, 0) ? 1 : 0))
                .then(literal("random").requires(ReEnchanted::canManage)
                        .then(argument("quantidade", IntegerArgumentType.integer(1, 43)).executes(c ->
                                roulette.random(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "quantidade")))))
                .then(literal("remove").requires(ReEnchanted::canManage)
                        .then(argument("encantamento", StringArgumentType.word()).executes(c ->
                                roulette.applyOne(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "encantamento"), -1) ? 1 : 0)))
                .then(literal("apply").requires(ReEnchanted::canManage)
                        .then(argument("encantamento", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        ctx.getSource().getServer().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                                                .keySet().stream().filter(id -> id.getNamespace().equals("minecraft"))
                                                .map(id -> id.getPath()), builder))
                                .executes(c -> roulette.applyOne(c.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(c, "encantamento"), 0) ? 1 : 0)
                                .then(argument("nivel", IntegerArgumentType.integer(1, 255)).executes(c ->
                                        roulette.applyOne(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "encantamento"),
                                                IntegerArgumentType.getInteger(c, "nivel")) ? 1 : 0))))
                .then(literal("roll").requires(ReEnchanted::canManage).executes(c ->
                        roulette.rollOne(c.getSource().getPlayerOrException()) ? 1 : 0))
                .then(literal("now").requires(ReEnchanted::canManage).executes(c -> {
                    int count = roulette.rollAll();
                    c.getSource().sendSuccess(() -> Component.literal("Giros iniciados: " + count), false);
                    return count;
                }))
                .then(literal("pause").requires(ReEnchanted::canManage).executes(c -> {
                    roulette.pause(true);
                    return status(c.getSource());
                }))
                .then(literal("start").requires(ReEnchanted::canManage).executes(c -> {
                    roulette.pause(false);
                    return status(c.getSource());
                }))
                .then(literal("set").requires(ReEnchanted::canManage)
                        .then(argument("segundos", IntegerArgumentType.integer(RouletteConfig.MIN, RouletteConfig.MAX))
                                .executes(c -> {
                                    roulette.changeInterval(IntegerArgumentType.getInteger(c, "segundos"));
                                    return status(c.getSource());
                                })))
                .then(literal("reload").requires(ReEnchanted::canManage).executes(c -> {
                    try {
                        roulette.reload();
                        return status(c.getSource());
                    } catch (IOException ex) {
                        LOG.warn("Erro ao recarregar reenchanted.json", ex);
                        c.getSource().sendFailure(Component.literal("Confira reenchanted.json. As regras anteriores continuam ativas."));
                        return 0;
                    }
                })));
    }
}
