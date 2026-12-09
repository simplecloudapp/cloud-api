package simplecloud

import sdk "github.com/simplecloudapp/cloud-api/go/sdk"

type Component = sdk.Component
type AdventureClient = sdk.AdventureClient
type Audience = sdk.Audience
type Title = sdk.Title
type TitleTimes = sdk.TitleTimes
type Book = sdk.Book
type Sound = sdk.Sound
type SoundStop = sdk.SoundStop
type SoundSource = sdk.SoundSource
type BossBar = sdk.BossBar
type BossBarColor = sdk.BossBarColor
type BossBarOverlay = sdk.BossBarOverlay
type BossBarFlag = sdk.BossBarFlag

const (
	SoundSourceMaster  = sdk.SoundSourceMaster
	SoundSourceMusic   = sdk.SoundSourceMusic
	SoundSourceRecord  = sdk.SoundSourceRecord
	SoundSourceWeather = sdk.SoundSourceWeather
	SoundSourceBlock   = sdk.SoundSourceBlock
	SoundSourceHostile = sdk.SoundSourceHostile
	SoundSourceNeutral = sdk.SoundSourceNeutral
	SoundSourcePlayer  = sdk.SoundSourcePlayer
	SoundSourceAmbient = sdk.SoundSourceAmbient
	SoundSourceVoice   = sdk.SoundSourceVoice
)

const (
	BossBarColorPink   = sdk.BossBarColorPink
	BossBarColorBlue   = sdk.BossBarColorBlue
	BossBarColorRed    = sdk.BossBarColorRed
	BossBarColorGreen  = sdk.BossBarColorGreen
	BossBarColorYellow = sdk.BossBarColorYellow
	BossBarColorPurple = sdk.BossBarColorPurple
	BossBarColorWhite  = sdk.BossBarColorWhite
)

const (
	BossBarOverlayProgress  = sdk.BossBarOverlayProgress
	BossBarOverlayNotched6  = sdk.BossBarOverlayNotched6
	BossBarOverlayNotched10 = sdk.BossBarOverlayNotched10
	BossBarOverlayNotched12 = sdk.BossBarOverlayNotched12
	BossBarOverlayNotched20 = sdk.BossBarOverlayNotched20
)

const (
	BossBarFlagDarkenScreen   = sdk.BossBarFlagDarkenScreen
	BossBarFlagPlayBossMusic  = sdk.BossBarFlagPlayBossMusic
	BossBarFlagCreateWorldFog = sdk.BossBarFlagCreateWorldFog
)

func Text(text string) Component { return sdk.Text(text) }
