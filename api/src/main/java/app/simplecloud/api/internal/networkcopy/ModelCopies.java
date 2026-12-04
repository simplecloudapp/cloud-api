package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import com.google.gson.Gson;
import com.google.gson.JsonElement;

/**
 * Copies of the generated model objects that share nothing with the original, also not nested maps, lists and
 * objects.
 */
public final class ModelCopies {
    // Writes nulls, because a field left out of the JSON gets the model's default, which for a list is an empty list.
    private static final Gson NULL_WRITING_GSON = JSON.getGson().newBuilder().serializeNulls().create();

    private ModelCopies() {
    }

    // Through the generated JSON adapters, so a field added to a model is copied too.
    public static <T> T copyDeeply(T model) {
        JsonElement modelJson = NULL_WRITING_GSON.toJsonTree(model);
        @SuppressWarnings("unchecked")
        T copy = (T) NULL_WRITING_GSON.fromJson(modelJson, model.getClass());
        return copy;
    }
}
