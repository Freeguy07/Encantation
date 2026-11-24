package com.encantation.weather;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;

import java.util.function.Predicate;

public final class WeatherCommandHelper {
    private WeatherCommandHelper() {
    }

    /**
     * Rebuilds a literal command builder so that its root requirement also allows {@code extraRootAccess},
     * while preserving the original root requirement on every existing child subcommand.
     */
    public static <S> LiteralArgumentBuilder<S> relaxRootAndGuardChildren(
            LiteralArgumentBuilder<S> builder,
            Predicate<S> extraRootAccess
    ) {
        Predicate<S> originalRootRequirement = builder.getRequirement();
        LiteralArgumentBuilder<S> rebuilt = LiteralArgumentBuilder.<S>literal(builder.getLiteral())
                .requires(source -> originalRootRequirement.test(source) || extraRootAccess.test(source));

        if (builder.getCommand() != null) {
            rebuilt.executes(builder.getCommand());
        }
        if (builder.getRedirect() != null) {
            rebuilt.forward(builder.getRedirect(), builder.getRedirectModifier(), builder.isFork());
        }

        for (CommandNode<S> child : builder.getArguments()) {
            rebuilt.then(guardChild(child, originalRootRequirement));
        }

        return rebuilt;
    }

    private static <S> CommandNode<S> guardChild(CommandNode<S> child, Predicate<S> parentRequirement) {
        ArgumentBuilder<S, ?> copy = child.createBuilder();
        Predicate<S> existingRequirement = child.getRequirement();
        copy.requires(source -> parentRequirement.test(source) && existingRequirement.test(source));
        for (CommandNode<S> grandchild : child.getChildren()) {
            copy.then(grandchild);
        }
        return copy.build();
    }
}
