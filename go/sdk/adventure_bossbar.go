package simplecloud

import adventurev1 "buf.build/gen/go/simplecloud/adventure/protocolbuffers/go"

// BossBar is shown again with ShowBossBar to update it. The ID identifies it per audience.
type BossBar struct {
	ID       string
	Title    Component
	Progress float32
	Color    BossBarColor
	Overlay  BossBarOverlay
	Flags    []BossBarFlag
}

func (a *Audience) ShowBossBar(bar BossBar) error {
	return a.publish("bossbar", &adventurev1.SendBossBarRequest{BossBar: &adventurev1.AdventureBossBar{
		Id:       a.bossBarID(bar.ID),
		Title:    component(bar.Title),
		Progress: bar.Progress,
		Color:    bar.Color,
		Overlay:  bar.Overlay,
		Flags:    bar.Flags,
	}})
}

func (a *Audience) HideBossBar(id string) error {
	return a.publish("bossbar-remove", &adventurev1.SendBossBarRemoveRequest{BossBarId: a.bossBarID(id)})
}

func (a *Audience) bossBarID(id string) string {
	return id + "@" + a.prefix
}
