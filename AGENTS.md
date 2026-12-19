# Cloud API

## Java compatibility

- Keep `:api`, `:platform:shared`, and the BungeeCord, Folia, Paper, Spigot, Spigot Legacy and Velocity plugins compatible with Java 21. Java 21 APIs such as `Thread.startVirtualThread` are safe to use here.
- The Fabric (also used by Quilt) and NeoForge plugins target Java 25. Keep Java 25 APIs and dependencies inside those modules.
- Check the module's Gradle toolchain and run affected tests on its minimum JDK. CI starts Gradle with JDK 25.
- Spigot Legacy supports older Minecraft versions and still requires Java 21. Check the Java version selected by the server blueprint. A host can have several JDKs installed.
