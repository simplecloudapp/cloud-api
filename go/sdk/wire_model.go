package simplecloud

import (
	"encoding/json"
	"fmt"
)

func mapWireResponse[T any](source any, err error) (*T, error) {
	if err != nil || source == nil {
		return nil, err
	}
	return mapWireModel[T](source)
}

func mapWireModel[T any](source any) (*T, error) {
	payload, err := json.Marshal(source)
	if err != nil {
		return nil, fmt.Errorf("simplecloud: map wire model: %w", err)
	}
	var result T
	if err := json.Unmarshal(payload, &result); err != nil {
		return nil, fmt.Errorf("simplecloud: map wire model: %w", err)
	}
	return &result, nil
}
