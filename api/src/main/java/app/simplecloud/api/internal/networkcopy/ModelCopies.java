package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import com.google.gson.Gson;
import com.google.gson.JsonElement;

/**
 * Copies of the generated model objects that share nothing with the original, also not nested maps, lists and
 * objects.
 */
public final class ModelCopies {

    private ModelCopies() {
    }

    // Through the generated JSON adapters, so a field added to a model is copied too.
    public static <T> T copyDeeply(T model) {
        Gson gson = JSON.getGson();
        JsonElement modelJson = gson.toJsonTree(model);
        @SuppressWarnings("unchecked")
        T copy = (T) gson.fromJson(modelJson, model.getClass());
        return copy;
    }
}
