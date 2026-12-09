package simplecloud

import (
	"context"
	"errors"
	"fmt"
	"net/http"
	"time"
)

const (
	lookupRetryDelay = 200 * time.Millisecond
	lookupRetries    = 2
)

func lookupFirst[T any](ctx context.Context, list func() ([]T, *http.Response, error), matches func(*T) bool, description string) (*T, *http.Response, error) {
	value, response, err := findFirst(list, matches, description)
	for attempt := 0; attempt < lookupRetries && errors.Is(err, ErrNotFound); attempt++ {
		timer := time.NewTimer(lookupRetryDelay)
		select {
		case <-ctx.Done():
			timer.Stop()
			return value, response, err
		case <-timer.C:
		}
		value, response, err = findFirst(list, matches, description)
	}
	return value, response, err
}

func findFirst[T any](list func() ([]T, *http.Response, error), matches func(*T) bool, description string) (*T, *http.Response, error) {
	items, response, err := list()
	if err != nil {
		return nil, response, err
	}
	for index := range items {
		if matches(&items[index]) {
			return &items[index], response, nil
		}
	}
	return nil, response, fmt.Errorf("%w: %s", ErrNotFound, description)
}
