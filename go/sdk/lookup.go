package simplecloud

import (
	"context"
	"errors"
	"fmt"
	"time"
)

const (
	lookupRetryDelay = 200 * time.Millisecond
	lookupRetries    = 2
)

func lookupFirst[T any](ctx context.Context, list func() ([]T, error), matches func(*T) bool, description string) (*T, error) {
	value, err := findFirst(list, matches, description)
	for attempt := 0; attempt < lookupRetries && errors.Is(err, ErrNotFound); attempt++ {
		timer := time.NewTimer(lookupRetryDelay)
		select {
		case <-ctx.Done():
			timer.Stop()
			return value, err
		case <-timer.C:
		}
		value, err = findFirst(list, matches, description)
	}
	return value, err
}

func findFirst[T any](list func() ([]T, error), matches func(*T) bool, description string) (*T, error) {
	items, err := list()
	if err != nil {
		return nil, err
	}
	for index := range items {
		if matches(&items[index]) {
			return &items[index], nil
		}
	}
	return nil, fmt.Errorf("%w: %s", ErrNotFound, description)
}
