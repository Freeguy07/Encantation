package com.encantation.bloodmoon;

import com.encantation.Encantation;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = Encantation.MODID)
public final class BloodMoonCommand {
    private BloodMoonCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("bloodmoon")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("summon")
                                .executes(context -> executeSummon(context.getSource())))
        );
    }

    private static int executeSummon(CommandSourceStack source) {
        ServerLevel overworld = source.getServer().overworld();
        BloodMoonManager.SummonResult result = BloodMoonManager.summonBloodMoon(overworld);
        return switch (result) {
            case DISABLED -> {
                source.sendFailure(Component.translatable("encantation.command.blood_moon.disabled"));
                yield 0;
            }
            case STARTED_IMMEDIATELY -> {
                source.sendSuccess(() -> Component.translatable("encantation.command.blood_moon.summon.immediate"), true);
                yield 1;
            }
            case SCHEDULED_TONIGHT -> {
                source.sendSuccess(() -> Component.translatable("encantation.command.blood_moon.summon.tonight"), true);
                yield 1;
            }
        };
    }
}
