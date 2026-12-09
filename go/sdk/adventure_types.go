package simplecloud

import adventurev1 "buf.build/gen/go/simplecloud/adventure/protocolbuffers/go"

type SoundSource = adventurev1.SoundSource

const (
	SoundSourceUnspecified = adventurev1.SoundSource_SOUND_SOURCE_UNSPECIFIED
	SoundSourceMaster      = adventurev1.SoundSource_SOUND_SOURCE_MASTER
	SoundSourceMusic       = adventurev1.SoundSource_SOUND_SOURCE_MUSIC
	SoundSourceRecord      = adventurev1.SoundSource_SOUND_SOURCE_RECORD
	SoundSourceWeather     = adventurev1.SoundSource_SOUND_SOURCE_WEATHER
	SoundSourceBlock       = adventurev1.SoundSource_SOUND_SOURCE_BLOCK
	SoundSourceHostile     = adventurev1.SoundSource_SOUND_SOURCE_HOSTILE
	SoundSourceNeutral     = adventurev1.SoundSource_SOUND_SOURCE_NEUTRAL
	SoundSourcePlayer      = adventurev1.SoundSource_SOUND_SOURCE_PLAYER
	SoundSourceAmbient     = adventurev1.SoundSource_SOUND_SOURCE_AMBIENT
	SoundSourceVoice       = adventurev1.SoundSource_SOUND_SOURCE_VOICE
)

type BossBarColor = adventurev1.BossBarColor

const (
	BossBarColorPink   = adventurev1.BossBarColor_BOSS_BAR_COLOR_PINK
	BossBarColorBlue   = adventurev1.BossBarColor_BOSS_BAR_COLOR_BLUE
	BossBarColorRed    = adventurev1.BossBarColor_BOSS_BAR_COLOR_RED
	BossBarColorGreen  = adventurev1.BossBarColor_BOSS_BAR_COLOR_GREEN
	BossBarColorYellow = adventurev1.BossBarColor_BOSS_BAR_COLOR_YELLOW
	BossBarColorPurple = adventurev1.BossBarColor_BOSS_BAR_COLOR_PURPLE
	BossBarColorWhite  = adventurev1.BossBarColor_BOSS_BAR_COLOR_WHITE
)

type BossBarOverlay = adventurev1.BossBarOverlay

const (
	BossBarOverlayProgress  = adventurev1.BossBarOverlay_BOSS_BAR_OVERLAY_PROGRESS
	BossBarOverlayNotched6  = adventurev1.BossBarOverlay_BOSS_BAR_OVERLAY_NOTCHED_6
	BossBarOverlayNotched10 = adventurev1.BossBarOverlay_BOSS_BAR_OVERLAY_NOTCHED_10
	BossBarOverlayNotched12 = adventurev1.BossBarOverlay_BOSS_BAR_OVERLAY_NOTCHED_12
	BossBarOverlayNotched20 = adventurev1.BossBarOverlay_BOSS_BAR_OVERLAY_NOTCHED_20
)

type BossBarFlag = adventurev1.BossBarFlag

const (
	BossBarFlagDarkenScreen   = adventurev1.BossBarFlag_BOSS_BAR_FLAG_DARKEN_SCREEN
	BossBarFlagPlayBossMusic  = adventurev1.BossBarFlag_BOSS_BAR_FLAG_PLAY_BOSS_MUSIC
	BossBarFlagCreateWorldFog = adventurev1.BossBarFlag_BOSS_BAR_FLAG_CREATE_WORLD_FOG
)
