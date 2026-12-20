package io.github.abakumovoleg.proto.navigator;

import com.intellij.codeInsight.navigation.actions.GotoImplementationAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import org.jetbrains.annotations.NotNull;

public final class ProtoAwareGotoImplementationAction extends GotoImplementationAction {
    @Override
    public void update(@NotNull AnActionEvent event) {
        if (ImplementationNavigation.supports(event)) {
            event.getPresentation().setEnabledAndVisible(true);
        } else {
            super.update(event);
        }
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        if (!ImplementationNavigation.tryNavigate(event)) {
            super.actionPerformed(event);
        }
    }
}
