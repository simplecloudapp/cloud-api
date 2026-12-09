package simplecloud

import adventurev1 "buf.build/gen/go/simplecloud/adventure/protocolbuffers/go"

type Sound struct {
	Name   string
	Source SoundSource
	Volume float32
	Pitch  float32
}

// SoundStop stops sounds by name, by source, or all sounds if both are empty.
type SoundStop struct {
	Name   string
	Source SoundSource
}

func (a *Audience) PlaySound(sound Sound) error {
	return a.publish("sound", &adventurev1.SendPlaySoundRequest{Sound: sound.proto()})
}

func (a *Audience) PlaySoundAt(sound Sound, x, y, z float64) error {
	return a.publish("sound-at", &adventurev1.SendPlaySoundAtCoordinatesRequest{
		Sound:       sound.proto(),
		Coordinates: &adventurev1.SoundCoordinates{X: x, Y: y, Z: z},
	})
}

func (a *Audience) StopSound(stop SoundStop) error {
	request := &adventurev1.SendStopSoundRequest{}
	if stop.Name != "" {
		request.Sound = &stop.Name
	}
	if stop.Source != SoundSourceUnspecified {
		request.Source = &stop.Source
	}
	return a.publish("stop-sound", request)
}

func (s Sound) proto() *adventurev1.AdventureSound {
	return &adventurev1.AdventureSound{Sound: s.Name, Source: s.Source, Volume: s.Volume, Pitch: s.Pitch}
}
