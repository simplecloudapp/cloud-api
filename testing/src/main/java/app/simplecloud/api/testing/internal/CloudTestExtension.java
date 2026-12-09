package app.simplecloud.api.testing.internal;

import app.simplecloud.api.testing.TestCloud;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;

public final class CloudTestExtension implements ParameterResolver {

    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(CloudTestExtension.class);

    @Override
    public boolean supportsParameter(ParameterContext parameterContext, @NonNull ExtensionContext extensionContext) {
        return parameterContext.getParameter().getType() == TestCloud.class;
    }

    @Override
    public Object resolveParameter(@NonNull ParameterContext parameterContext, ExtensionContext extensionContext) {
        return extensionContext
                .getStore(NAMESPACE)
                .computeIfAbsent(TestCloud.class, key -> TestCloud.create(), TestCloud.class);
    }
}
