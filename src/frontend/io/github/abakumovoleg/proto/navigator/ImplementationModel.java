package io.github.abakumovoleg.proto.navigator;

import com.jetbrains.rd.framework.FrameworkMarshallers;
import com.jetbrains.rd.framework.ISerializers;
import com.jetbrains.rd.framework.base.ISerializersOwner;
import com.jetbrains.rd.framework.base.RdExtBase;
import com.jetbrains.rd.framework.impl.RdCall;
import kotlin.Pair;
import org.jetbrains.annotations.NotNull;

final class ImplementationModel extends RdExtBase {
    static final String EXTENSION_NAME = "protoImplementationNavigation";

    final RdCall<String, String> search = new RdCall<>(
            FrameworkMarshallers.INSTANCE.getString(), FrameworkMarshallers.INSTANCE.getString());
    final RdCall<String, String> findUsages = new RdCall<>(
            FrameworkMarshallers.INSTANCE.getString(), FrameworkMarshallers.INSTANCE.getString());

    ImplementationModel() {
        getBindableChildren().add(new Pair<>("search", search));
        getBindableChildren().add(new Pair<>("findUsages", findUsages));
    }

    @Override
    public @NotNull ISerializersOwner getSerializersOwner() {
        return new ISerializersOwner() {
            @Override public void register(@NotNull ISerializers serializers) {}
            @Override public void registerSerializersCore(@NotNull ISerializers serializers) {}
        };
    }
}
