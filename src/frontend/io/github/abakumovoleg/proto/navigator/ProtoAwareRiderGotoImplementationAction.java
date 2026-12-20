package io.github.abakumovoleg.proto.navigator;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.jetbrains.rider.actions.base.RiderAnAction;
import org.jetbrains.annotations.NotNull;

public final class ProtoAwareRiderGotoImplementationAction extends RiderAnAction {
    public ProtoAwareRiderGotoImplementationAction() {
        super("GotoImplementations", null, null, null, "navigation.goto.implementation");
    }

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
