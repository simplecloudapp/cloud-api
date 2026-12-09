package simplecloud

import (
	"errors"
	"fmt"
	"net/http"

	"github.com/simplecloudapp/cloud-api/go/generated"
)

// ErrNotFound indicates that a facade lookup returned no matching resource.
var ErrNotFound = errors.New("simplecloud: resource not found")

// APIError is returned when the controller answers a request with an error status.
// errors.Is(err, ErrNotFound) reports true for a 404.
type APIError struct {
	StatusCode int
	Body       string
}

func (e *APIError) Error() string {
	return fmt.Sprintf("simplecloud: controller returned %d: %s", e.StatusCode, e.Body)
}

func (e *APIError) Is(target error) bool {
	return target == ErrNotFound && e.StatusCode == http.StatusNotFound
}

func execute[T any](result T, response *http.Response, err error) (T, error) {
	var openAPIError *generated.GenericOpenAPIError
	if err == nil || response == nil || !errors.As(err, &openAPIError) {
		return result, err
	}
	return result, &APIError{StatusCode: response.StatusCode, Body: string(openAPIError.Body())}
}
