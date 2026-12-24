# Cloud API

![Banner][banner]

<div align="center">

[![Modrinth][badge-modrinth]][modrinth]
[![License][badge-license]][license]
<br>

[![Discord][badge-discord]][social-discord]
[![Follow @simplecloudapp][badge-x]][social-x]
[![Follow @simplecloudapp][badge-bluesky]][social-bluesky]
[![Follow @simplecloudapp][badge-youtube]][social-youtube]
<br>

[Report a Bug][issue-bug-report]
·
[Request a Feature][issue-feature-request]
<br>

🌟 Give us a star — your support means the world to us!
</div>
<br>

This is the API for [SimpleCloud](https://simplecloud.app), a free tool for running and managing Minecraft server networks from one dashboard, on your own machines. You need a SimpleCloud network to use it.

> All information about this project can be found in our detailed [documentation][docs-thisproject].

The official SDK for the SimpleCloud controller. Manage groups, servers, persistent servers and players and listen to events.

## Features

- [x] **Easy API Use**: Just add the plugin to your server and include the api as a provided artifact.
- [x] **Supported Server Software**: Supports every major platform.
- [x] **Easy API access**: Use every api method we provide, just from one interface.
- [x] **Go SDK**: Use the API from Go services and tools.

## Server Installation

- Put the Spigot, Paper, Folia, BungeeCord, and Velocity JAR in the server's `plugins` directory.
- Put the Fabric/Quilt or NeoForge JAR in the server's `mods` directory.
- Fabric, Quilt, and NeoForge support is server-side only, targets Minecraft 26.2 to 26.3, and does not require clients to install the mod.

## Usage

### Java & Kotlin

> For always up-to-date artifacts visit [dev artifacts][dev-artifacts] or [artifacts][artifacts].

> Note: If you want to use the dev version, you have to use the [snapshot repository][snapshots].

#### Gradle Kotlin

```kt
compileOnly("app.simplecloud.api:api:VERSION")
```

#### Gradle Groovy

```groovy
compileOnly 'app.simplecloud.api:api:VERSION'
```

#### Maven

```xml
<dependencies>
    <dependency>
        <groupId>app.simplecloud.api</groupId>
        <artifactId>api</artifactId>
        <version>VERSION</version>
        <scope>provided</scope>
    </dependency>
</dependencies>
```

#### Updating properties and configurations in 0.1.0-platform.67

Maps, tag lists and lists of servers, groups and persistent servers returned by the Java API
are read-only, including the maps and lists inside properties.
Editing them throws `UnsupportedOperationException`. To save a change, send just the keys you
want to update.

```java
api.server().updateServerProperty(server.getServerId(), "gameState", "INGAME");
```

For request objects, set the properties or tags on the builder or use the request's setter.
Requests copy the maps and tag lists you supply, including nested maps and lists.
You can still edit your original collections.

On a `Group` or `PersistentServer`, each call to `getSource()` or `getWorkflows()` returns
an independent, editable copy when the configuration exists. The same applies to
`getScaling()` and `getDeployment()` on a `Group`, including nested settings. Keep the copy
you edit and send it in an update. Calling the getter again gives you the original
settings.

```java
ScalingConfig scaling = group.getScaling();
if (scaling != null) {
    scaling.setMinServers(2);
    UpdateGroupRequest update = UpdateGroupRequest.builder().scaling(scaling).build();
    api.group().updateGroup(group.getServerGroupId(), update);
}
```

#### Filters and the Controller URL in 0.1.0-platform.67

Pass each filter value separately, so `filterByServerGroupName("lobby", "bedwars")` instead of
`filterByServerGroupName("lobby,bedwars")`. These filters fail the returned future with
`INVALID_REQUEST`:

- a name or tag that is blank, contains a comma or has spaces around it
- an ID that is not a UUID
- a limit outside 1–500 for groups or persistent servers

`CloudApiOptions.Builder.build()` and `CloudApi.create(...)` throw `IllegalArgumentException` if the
Controller URL is not an HTTP or HTTPS URL.

#### Sharing connections

Plugins using the same installed API share connections when their network, credential,
Controller URL, NATS URL and failover delay match. Plugins bundling their own API classes
use separate connections. Close each instance when you finish using it. The last close
releases the shared connections.

### Go

> Requires Go 1.26 or newer. For usage and examples see the [Go SDK README](go/README.md).

```sh
go get github.com/simplecloudapp/cloud-api/go
```

## Contributing

Contributions to SimpleCloud are welcome and highly appreciated. However, before you jump right into it, we would like
you to read our [Contribution Guide][docs-contribute].

## License

This repository is licensed under [Apache 2.0][license].


<!-- LINK GROUP -->

<!-- ✅ PLEASE EDIT -->

[banner]: https://raw.githubusercontent.com/simplecloudapp/branding/main/readme/banner/cloud-api.png

[issue-bug-report]: https://github.com/simplecloudapp/cloud-api/issues/new?labels=bug&projects=template=01_BUG-REPORT.yml&title=%5BBUG%5D+%3Ctitle%3E

[issue-feature-request]: https://github.com/simplecloudapp/cloud-api/discussions/new?category=ideas

[docs-thisproject]: https://simplecloud.app/docs/en/developer/overview

[docs-contribute]: https://simplecloud.app/docs/contribute

[modrinth]: https://modrinth.com/organization/simplecloud

[dev]: https://repo.simplecloud.app/#/snapshots/app/simplecloud/cloud-api


[artifacts]: https://repo.simplecloud.app/#/snapshots/app/simplecloud/api/cloud-api

[dev-artifacts]: https://repo.simplecloud.app/#/snapshots/app/simplecloud/cloud-api

[badge-maven-central]: https://img.shields.io/maven-central/v/app.simplecloud.api/cloud-api?labelColor=18181b&style=flat-square&color=65a30d&label=Release

[badge-dev]: https://repo.simplecloud.app/api/badge/latest/snapshots/app/simplecloud/api/cloud-api?name=Dev&style=flat-square&color=0ea5e9

<!-- ⛔ DON'T TOUCH -->

[license]: https://opensource.org/licenses/Apache-2.0

[snapshots]: https://repo.simplecloud.app/#/snapshots

[social-x]: https://x.com/simplecloudapp

[social-bluesky]: https://bsky.app/profile/simplecloud.app

[social-youtube]: https://www.youtube.com/@thesimplecloud9075

[social-discord]: https://discord.simplecloud.app

[badge-modrinth]: https://img.shields.io/badge/modrinth-18181b.svg?style=flat-square&logo=modrinth

[badge-license]: https://img.shields.io/badge/apache%202.0-blue.svg?style=flat-square&label=license&labelColor=18181b&style=flat-square&color=e11d48

[badge-discord]: https://img.shields.io/badge/Community_Discord-d95652.svg?style=flat-square&logo=discord&color=27272a

[badge-x]: https://img.shields.io/badge/Follow_@simplecloudapp-d95652.svg?style=flat-square&logo=x&color=27272a

[badge-bluesky]: https://img.shields.io/badge/Follow_@simplecloud.app-d95652.svg?style=flat-square&logo=bluesky&color=27272a

[badge-youtube]: https://img.shields.io/badge/youtube-d95652.svg?style=flat-square&logo=youtube&color=27272a
