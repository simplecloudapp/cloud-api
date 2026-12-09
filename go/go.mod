module github.com/simplecloudapp/cloud-api/go

go 1.26.0

require (
	buf.build/gen/go/simplecloud/adventure/protocolbuffers/go v1.36.12-20261129131252-53ce0d382bb5.2
	buf.build/gen/go/simplecloud/controller/protocolbuffers/go v1.36.12-20261129145843-d9a8aee99bab.2
	buf.build/gen/go/simplecloud/player/protocolbuffers/go v1.36.12-20261129131252-055f15e5b735.2
	github.com/nats-io/nats.go v1.56.0
	google.golang.org/protobuf v1.36.12
)

require (
	github.com/klauspost/compress v1.20.5 // indirect
	github.com/nats-io/nkeys v0.4.18 // indirect
	github.com/nats-io/nuid v1.0.1 // indirect
	golang.org/x/crypto v0.60.0 // indirect
	golang.org/x/sys v0.50.0 // indirect
)
