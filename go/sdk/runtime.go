package simplecloud

import (
	"os"
	"strconv"
	"strings"
)

// Runtime describes the server this process runs as, read from the variables the serverhost sets.
type Runtime struct {
	ServerID    string
	GroupName   string
	NumericalID int
}

// CurrentRuntime reads SIMPLECLOUD_UNIQUE_ID, SIMPLECLOUD_GROUP and SIMPLECLOUD_NUMERICAL_ID.
// NumericalID is -1 if it is not set.
func CurrentRuntime() Runtime {
	numericalID, err := strconv.Atoi(runtimeValue("SIMPLECLOUD_NUMERICAL_ID"))
	if err != nil || numericalID < 0 {
		numericalID = -1
	}
	return Runtime{
		ServerID:    runtimeValue("SIMPLECLOUD_UNIQUE_ID"),
		GroupName:   runtimeValue("SIMPLECLOUD_GROUP"),
		NumericalID: numericalID,
	}
}

// ServerName returns the cloud name such as lobby-1, the group name without a numerical ID,
// or the server ID without a group.
func (r Runtime) ServerName() string {
	if r.GroupName == "" {
		return r.ServerID
	}
	if r.NumericalID < 0 {
		return r.GroupName
	}
	return r.GroupName + "-" + strconv.Itoa(r.NumericalID)
}

func runtimeValue(name string) string {
	return strings.TrimSpace(os.Getenv(name))
}
