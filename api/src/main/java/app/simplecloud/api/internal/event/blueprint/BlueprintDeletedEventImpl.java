package app.simplecloud.api.internal.event.blueprint;

import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.event.blueprint.BlueprintDeletedEvent;
import app.simplecloud.api.internal.blueprint.BlueprintImpl;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;

final class BlueprintDeletedEventImpl implements BlueprintDeletedEvent {
    private final build.buf.gen.simplecloud.controller.v2.BlueprintDeletedEvent delegate;

    BlueprintDeletedEventImpl(build.buf.gen.simplecloud.controller.v2.BlueprintDeletedEvent delegate) {
        this.delegate = delegate;
    }

    @Override
    public String getNetworkId() {
        return delegate.getNetworkId();
    }

    @Override
    public String getBlueprintId() {
        return delegate.getBlueprintId();
    }

    @Override
    public @Nullable String getName() {
        String name = delegate.getName();
        return name.isEmpty() ? null : name;
    }

    @Override
    public @Nullable Blueprint getBlueprint() {
        return delegate.hasConfig() ? BlueprintImpl.from(delegate.getConfig(), null, null) : null;
    }

    @Override
    public String getTimestamp() {
        return Instant.ofEpochSecond(delegate.getTimestamp()).toString();
    }
}
