package simplecloud

import (
	"os"
	"testing"
	"time"

	adventurev1 "buf.build/gen/go/simplecloud/adventure/protocolbuffers/go"
	"github.com/nats-io/nats.go"
	"google.golang.org/protobuf/proto"
)

func TestSendMessagePublishesTheComponentToThePlayer(t *testing.T) {
	url := os.Getenv("NATS_TEST_URL")
	if url == "" {
		t.Skip("set NATS_TEST_URL to run broker integration tests")
	}
	proxy, err := nats.Connect(url)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(proxy.Close)
	subscription, err := proxy.SubscribeSync(testNetworkID + ".adventure.player.player-1.message")
	if err != nil {
		t.Fatal(err)
	}
	if err := proxy.Flush(); err != nil {
		t.Fatal(err)
	}

	client := newNATSTestClient(t, url, nil)
	if err := client.Adventure.Player("player-1").SendMessage(Text("Hello")); err != nil {
		t.Fatal(err)
	}

	message, err := subscription.NextMsg(5 * time.Second)
	if err != nil {
		t.Fatal(err)
	}
	request := &adventurev1.SendMessageRequest{}
	if err := proto.Unmarshal(message.Data, request); err != nil {
		t.Fatal(err)
	}
	if got := request.GetMessage().GetJson(); got != `{"text":"Hello"}` {
		t.Fatalf("message = %s", got)
	}
}
