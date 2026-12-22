package app.simplecloud.api.internal.blueprint;

import app.simplecloud.api.web.ApiException;

/** Creates a group or persistent server once its own blueprint exists. */
public interface BlueprintOwnerCreation<T> {

    /** Such as "group", for error messages. */
    String getOwnerKind();

    String getOwnerName();

    T create(String blueprintId) throws ApiException;

    boolean ownerExistsWithBlueprint(String blueprintId) throws ApiException;
}
