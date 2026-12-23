package app.simplecloud.api.internal.blueprint;

import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface ServerUrlResolver {
    @Nullable String resolve(String software, String version);
}
