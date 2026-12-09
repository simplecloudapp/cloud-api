package app.simplecloud.api.internal.integration.adventure;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.CloudApiImpl;
import build.buf.gen.simplecloud.adventure.v1.*;
import io.nats.client.Connection;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import org.jspecify.annotations.NonNull;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * An Adventure Audience implementation that sends all actions via NATS
 * to be handled by the target (player, server, or group).
 */
public final class RemoteAudience implements Audience {

    private static final Map<BossBar, String> BOSS_BAR_IDS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<BossBar, Map<String, BossBar.Listener>> BOSS_BAR_LISTENERS = new WeakHashMap<>();

    private final Connection nats;
    private final String subjectPrefix;

    private RemoteAudience(Connection nats, String subjectPrefix) {
        this.nats = nats;
        this.subjectPrefix = subjectPrefix;
    }

    public static Builder builder(Connection nats, String networkId) {
        return new Builder(nats, networkId);
    }

    public static Builder builder(CloudApi cloudApi) {
        if (!(cloudApi instanceof CloudApiImpl impl)) {
            throw new IllegalArgumentException("CloudApi must be an instance of CloudApiImpl");
        }
        return new Builder(impl.getNatsConnection(), cloudApi.getNetworkId());
    }

    public static final class Builder {
        private final Connection nats;
        private final String networkId;

        private Builder(Connection nats, String networkId) {
            this.nats = nats;
            this.networkId = networkId;
        }

        public RemoteAudience forPlayer(UUID playerUUID) {
            String subjectPrefix = networkId + ".adventure.player." + playerUUID + ".";
            return new RemoteAudience(nats, subjectPrefix);
        }

        public RemoteAudience forServer(String serverId) {
            String subjectPrefix = networkId + ".adventure.server." + serverId + ".";
            return new RemoteAudience(nats, subjectPrefix);
        }

        public RemoteAudience forGroup(String groupName) {
            String subjectPrefix = networkId + ".adventure.group." + groupName + ".";
            return new RemoteAudience(nats, subjectPrefix);
        }
    }

    private void publish(String action, byte[] data) {
        nats.publish(subjectPrefix + action, data);
    }

    private AdventureComponent serialize(Component component) {
        return AdventureComponent.newBuilder()
                .setJson(GsonComponentSerializer.gson().serialize(component))
                .build();
    }

    @Override
    public void sendMessage(@NonNull Component message) {
        SendMessageRequest request =
                SendMessageRequest.newBuilder().setMessage(serialize(message)).build();
        publish("message", request.toByteArray());
    }

    @Override
    public void sendActionBar(@NonNull Component message) {
        SendActionbarRequest request =
                SendActionbarRequest.newBuilder().setMessage(serialize(message)).build();
        publish("actionbar", request.toByteArray());
    }

    @Override
    public void showTitle(Title title) {
        Title.Times times = title.times();
        if (times != null) {
            sendTitlePart(TitlePart.TIMES, times);
        }
        sendTitlePart(TitlePart.SUBTITLE, title.subtitle());
        sendTitlePart(TitlePart.TITLE, title.title());
    }

    @Override
    public <T> void sendTitlePart(@NonNull TitlePart<T> part, @NonNull T value) {
        if (part == TitlePart.TITLE) {
            SendTitleRequest request = SendTitleRequest.newBuilder()
                    .setTitle(serialize((Component) value))
                    .build();
            publish("title", request.toByteArray());
        } else if (part == TitlePart.SUBTITLE) {
            SendSubtitleRequest request = SendSubtitleRequest.newBuilder()
                    .setSubtitle(serialize((Component) value))
                    .build();
            publish("subtitle", request.toByteArray());
        } else if (part == TitlePart.TIMES) {
            Title.Times times = (Title.Times) value;
            TitleTimes protoTimes = TitleTimes.newBuilder()
                    .setFadeInMs(times.fadeIn().toMillis())
                    .setStayMs(times.stay().toMillis())
                    .setFadeOutMs(times.fadeOut().toMillis())
                    .build();
            SendTitleTimesRequest request =
                    SendTitleTimesRequest.newBuilder().setTimes(protoTimes).build();
            publish("title-times", request.toByteArray());
        }
    }

    @Override
    public void clearTitle() {
        publish("clear-title", new byte[0]);
    }

    @Override
    public void resetTitle() {
        publish("reset-title", new byte[0]);
    }

    @Override
    public void playSound(@NonNull Sound sound) {
        SendPlaySoundRequest request =
                SendPlaySoundRequest.newBuilder().setSound(convertSound(sound)).build();
        publish("sound", request.toByteArray());
    }

    @Override
    public void playSound(@NonNull Sound sound, double x, double y, double z) {
        SendPlaySoundAtCoordinatesRequest request = SendPlaySoundAtCoordinatesRequest.newBuilder()
                .setSound(convertSound(sound))
                .setCoordinates(
                        SoundCoordinates.newBuilder().setX(x).setY(y).setZ(z).build())
                .build();
        publish("sound-at", request.toByteArray());
    }

    @Override
    public void stopSound(SoundStop stop) {
        SendStopSoundRequest.Builder builder = SendStopSoundRequest.newBuilder();

        if (stop.sound() != null) {
            builder.setSound(Objects.requireNonNull(stop.sound()).asString());
        }
        if (stop.source() != null) {
            builder.setSource(convertSoundSource(Objects.requireNonNull(stop.source())));
        }

        publish("stop-sound", builder.build().toByteArray());
    }

    private String bossBarId(BossBar bar) {
        return BOSS_BAR_IDS.computeIfAbsent(bar, ignored -> UUID.randomUUID().toString()) + "@" + subjectPrefix;
    }

    @Override
    public void showBossBar(@NonNull BossBar bar) {
        publishBossBar(bar);
        synchronized (BOSS_BAR_LISTENERS) {
            Map<String, BossBar.Listener> listeners =
                    BOSS_BAR_LISTENERS.computeIfAbsent(bar, ignored -> new HashMap<>());
            if (!listeners.containsKey(subjectPrefix)) {
                BossBar.Listener listener = new BossBarUpdates();
                listeners.put(subjectPrefix, listener);
                bar.addListener(listener);
            }
        }
    }

    @Override
    public void hideBossBar(@NonNull BossBar bar) {
        synchronized (BOSS_BAR_LISTENERS) {
            Map<String, BossBar.Listener> listeners = BOSS_BAR_LISTENERS.get(bar);
            BossBar.Listener listener = listeners != null ? listeners.remove(subjectPrefix) : null;
            if (listener != null) {
                bar.removeListener(listener);
            }
            if (listeners != null && listeners.isEmpty()) {
                BOSS_BAR_LISTENERS.remove(bar);
            }
        }
        SendBossBarRemoveRequest request = SendBossBarRemoveRequest.newBuilder()
                .setBossBarId(bossBarId(bar))
                .build();
        publish("bossbar-remove", request.toByteArray());
    }

    private void publishBossBar(BossBar bar) {
        AdventureBossBar.Builder protoBossBar = AdventureBossBar.newBuilder()
                .setId(bossBarId(bar))
                .setTitle(serialize(bar.name()))
                .setProgress(bar.progress())
                .setColor(convertBossBarColor(bar.color()))
                .setOverlay(convertBossBarOverlay(bar.overlay()));
        for (BossBar.Flag flag : bar.flags()) {
            protoBossBar.addFlags(convertBossBarFlag(flag));
        }

        SendBossBarRequest request =
                SendBossBarRequest.newBuilder().setBossBar(protoBossBar).build();
        publish("bossbar", request.toByteArray());
    }

    private BossBarFlag convertBossBarFlag(BossBar.Flag flag) {
        return switch (flag) {
            case DARKEN_SCREEN -> BossBarFlag.BOSS_BAR_FLAG_DARKEN_SCREEN;
            case PLAY_BOSS_MUSIC -> BossBarFlag.BOSS_BAR_FLAG_PLAY_BOSS_MUSIC;
            case CREATE_WORLD_FOG -> BossBarFlag.BOSS_BAR_FLAG_CREATE_WORLD_FOG;
        };
    }

    private final class BossBarUpdates implements BossBar.Listener {

        @Override
        public void bossBarNameChanged(@NonNull BossBar bar, @NonNull Component oldName, @NonNull Component newName) {
            publishBossBar(bar);
        }

        @Override
        public void bossBarProgressChanged(@NonNull BossBar bar, float oldProgress, float newProgress) {
            publishBossBar(bar);
        }

        @Override
        public void bossBarColorChanged(
                @NonNull BossBar bar, BossBar.@NonNull Color oldColor, BossBar.@NonNull Color newColor) {
            publishBossBar(bar);
        }

        @Override
        public void bossBarOverlayChanged(
                @NonNull BossBar bar, BossBar.@NonNull Overlay oldOverlay, BossBar.@NonNull Overlay newOverlay) {
            publishBossBar(bar);
        }

        @Override
        public void bossBarFlagsChanged(
                @NonNull BossBar bar, @NonNull Set<BossBar.Flag> flagsAdded, @NonNull Set<BossBar.Flag> flagsRemoved) {
            publishBossBar(bar);
        }
    }

    @Override
    public void sendPlayerListHeaderAndFooter(@NonNull Component header, @NonNull Component footer) {
        SendPlayerListHeaderAndFooterRequest request = SendPlayerListHeaderAndFooterRequest.newBuilder()
                .setHeader(serialize(header))
                .setFooter(serialize(footer))
                .build();
        publish("player-list", request.toByteArray());
    }

    @Override
    public void openBook(Book book) {
        AdventureBook.Builder bookBuilder =
                AdventureBook.newBuilder().setTitle(serialize(book.title())).setAuthor(serialize(book.author()));

        for (Component page : book.pages()) {
            bookBuilder.addPages(serialize(page));
        }

        SendOpenBookRequest request =
                SendOpenBookRequest.newBuilder().setBook(bookBuilder.build()).build();
        publish("open-book", request.toByteArray());
    }

    private AdventureSound convertSound(Sound sound) {
        return AdventureSound.newBuilder()
                .setSound(sound.name().asString())
                .setSource(convertSoundSource(sound.source()))
                .setVolume(sound.volume())
                .setPitch(sound.pitch())
                .build();
    }

    private SoundSource convertSoundSource(Sound.Source source) {
        return switch (source) {
            case MUSIC -> SoundSource.SOUND_SOURCE_MUSIC;
            case RECORD -> SoundSource.SOUND_SOURCE_RECORD;
            case WEATHER -> SoundSource.SOUND_SOURCE_WEATHER;
            case BLOCK -> SoundSource.SOUND_SOURCE_BLOCK;
            case HOSTILE -> SoundSource.SOUND_SOURCE_HOSTILE;
            case NEUTRAL -> SoundSource.SOUND_SOURCE_NEUTRAL;
            case PLAYER -> SoundSource.SOUND_SOURCE_PLAYER;
            case AMBIENT -> SoundSource.SOUND_SOURCE_AMBIENT;
            case VOICE -> SoundSource.SOUND_SOURCE_VOICE;
            default -> SoundSource.SOUND_SOURCE_MASTER;
        };
    }

    private BossBarColor convertBossBarColor(BossBar.Color color) {
        return switch (color) {
            case BLUE -> BossBarColor.BOSS_BAR_COLOR_BLUE;
            case RED -> BossBarColor.BOSS_BAR_COLOR_RED;
            case GREEN -> BossBarColor.BOSS_BAR_COLOR_GREEN;
            case YELLOW -> BossBarColor.BOSS_BAR_COLOR_YELLOW;
            case PURPLE -> BossBarColor.BOSS_BAR_COLOR_PURPLE;
            case WHITE -> BossBarColor.BOSS_BAR_COLOR_WHITE;
            default -> BossBarColor.BOSS_BAR_COLOR_PINK;
        };
    }

    private BossBarOverlay convertBossBarOverlay(BossBar.Overlay overlay) {
        return switch (overlay) {
            case NOTCHED_6 -> BossBarOverlay.BOSS_BAR_OVERLAY_NOTCHED_6;
            case NOTCHED_10 -> BossBarOverlay.BOSS_BAR_OVERLAY_NOTCHED_10;
            case NOTCHED_12 -> BossBarOverlay.BOSS_BAR_OVERLAY_NOTCHED_12;
            case NOTCHED_20 -> BossBarOverlay.BOSS_BAR_OVERLAY_NOTCHED_20;
            default -> BossBarOverlay.BOSS_BAR_OVERLAY_PROGRESS;
        };
    }
}
