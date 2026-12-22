package app.simplecloud.api.internal.blueprint;

/** Always succeeds and returns the ID of the blueprint. */
record StubOwnerCreation(String ownerName) implements BlueprintOwnerCreation<String> {

    @Override
    public String getOwnerName() {
        return ownerName;
    }

    @Override
    public String getOwnerKind() {
        return "group";
    }

    @Override
    public String create(String blueprintId) {
        return blueprintId;
    }

    @Override
    public boolean ownerExistsWithBlueprint(String blueprintId) {
        return true;
    }
}
