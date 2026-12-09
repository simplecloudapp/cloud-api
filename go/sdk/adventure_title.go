package simplecloud

import (
	"time"

	adventurev1 "buf.build/gen/go/simplecloud/adventure/protocolbuffers/go"
)

type Title struct {
	Title    Component
	Subtitle Component
	Times    *TitleTimes
}

type TitleTimes struct {
	FadeIn  time.Duration
	Stay    time.Duration
	FadeOut time.Duration
}

type Book struct {
	Title  Component
	Author Component
	Pages  []Component
}

func (a *Audience) ShowTitle(title Title) error {
	if title.Times != nil {
		times := &adventurev1.TitleTimes{
			FadeInMs:  title.Times.FadeIn.Milliseconds(),
			StayMs:    title.Times.Stay.Milliseconds(),
			FadeOutMs: title.Times.FadeOut.Milliseconds(),
		}
		if err := a.publish("title-times", &adventurev1.SendTitleTimesRequest{Times: times}); err != nil {
			return err
		}
	}
	if err := a.publish("subtitle", &adventurev1.SendSubtitleRequest{Subtitle: component(title.Subtitle)}); err != nil {
		return err
	}
	return a.publish("title", &adventurev1.SendTitleRequest{Title: component(title.Title)})
}

func (a *Audience) ClearTitle() error {
	return a.publish("clear-title", &adventurev1.SendClearTitleRequest{})
}

func (a *Audience) ResetTitle() error {
	return a.publish("reset-title", &adventurev1.SendResetTitleRequest{})
}

func (a *Audience) OpenBook(book Book) error {
	pages := make([]*adventurev1.AdventureComponent, 0, len(book.Pages))
	for _, page := range book.Pages {
		pages = append(pages, component(page))
	}
	return a.publish("open-book", &adventurev1.SendOpenBookRequest{Book: &adventurev1.AdventureBook{
		Title:  component(book.Title),
		Author: component(book.Author),
		Pages:  pages,
	}})
}
