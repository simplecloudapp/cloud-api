package app.simplecloud.api.internal.blueprint;

import app.simplecloud.api.web.ApiException;

/** A group or persistent server that is created together with its own blueprint. */
public interface BlueprintOwner<T> {

    /** Such as "group", for error messages. */
    String getKind();

    String getName();

    T createWithBlueprint(String blueprintId) throws ApiException;

    boolean existsWithBlueprint(String blueprintId) throws ApiException;
}
