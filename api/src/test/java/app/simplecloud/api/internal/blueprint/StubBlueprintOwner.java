package app.simplecloud.api.internal.blueprint;

/** An owner whose creation always succeeds. It returns the ID of its blueprint. */
record StubBlueprintOwner(String name) implements BlueprintOwner<String> {

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getKind() {
        return "group";
    }

    @Override
    public String createWithBlueprint(String blueprintId) {
        return blueprintId;
    }

    @Override
    public boolean existsWithBlueprint(String blueprintId) {
        return true;
    }
}
