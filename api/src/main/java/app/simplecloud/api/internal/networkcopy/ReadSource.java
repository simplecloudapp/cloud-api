package app.simplecloud.api.internal.networkcopy;

public sealed interface ReadSource permits NetworkContents, ReadSource.Controller {
    enum Controller implements ReadSource {
        HTTP
    }
}
