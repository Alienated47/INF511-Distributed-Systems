package com.kvstore.distributed;

import com.kvstore.common.ErrorCode;
import com.kvstore.common.KeyMode;
import com.kvstore.common.Message;
import com.kvstore.common.NodeAddress;
import com.kvstore.common.Validator;
import com.kvstore.server.InMemoryKeyValueStore;
import com.kvstore.server.KvServer;
import com.kvstore.server.LocalRequestHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Three real nodes on localhost, wired exactly like ServerMain does it. */
class DistributedRequestHandlerTest {

    private static final int N = 3;
    private final Validator validator = new Validator(16, KeyMode.MAX, 4080);
    private final Partitioner partitioner = new Partitioner(N);

    private final List<InMemoryKeyValueStore> stores = new ArrayList<>();
    private final List<DistributedRequestHandler> handlers = new ArrayList<>();
    private final List<KvServer> servers = new ArrayList<>();
    private List<NodeAddress> nodes;

    /** Starts nodes 0..N-1, except the ids in 'down' (their port stays unused, so they are unreachable). */
    private void startCluster(int... down) throws Exception {
        nodes = new ArrayList<>();
        for (int i = 0; i < N; i++) {
            nodes.add(new NodeAddress("127.0.0.1", freePort()));
        }
        for (int id = 0; id < N; id++) {
            InMemoryKeyValueStore store = new InMemoryKeyValueStore(256);
            DistributedRequestHandler handler = new DistributedRequestHandler(
                    new LocalRequestHandler(store, validator), validator, partitioner,
                    new PeerClient(500, 65536), nodes, id);
            stores.add(store);
            handlers.add(handler);
            if (contains(down, id)) {
                continue;
            }
            KvServer server = new KvServer("127.0.0.1", nodes.get(id).port(), handler, 65536);
            server.start();
            Thread.startVirtualThread(server::serve);
            servers.add(server);
        }
    }

    @AfterEach
    void tearDown() {
        servers.forEach(KvServer::stop);
    }

    @Test
    void setOnOneNodeGetFromAnother() throws Exception {
        startCluster();
        for (int i = 0; i < 30; i++) {
            assertEquals("OK", handlers.get(i % N).handle(Message.setRequest("k" + i, "v" + i)).status());
        }
        for (int i = 0; i < 30; i++) {
            Message response = handlers.get((i + 1) % N).handle(Message.getRequest("k" + i));
            assertEquals("OK", response.status(), "k" + i);
            assertEquals("v" + i, response.value());
        }
    }

    @Test
    void eachKeyIsStoredOnlyOnItsOwner() throws Exception {
        startCluster();
        for (int i = 0; i < 30; i++) {
            handlers.get(0).handle(Message.setRequest("k" + i, "v"));
        }
        int total = 0;
        for (int id = 0; id < N; id++) {
            for (String key : stores.get(id).getAll().keySet()) {
                assertEquals(id, partitioner.ownerOf(key), key + " stored on the wrong node");
            }
            total += stores.get(id).size();
        }
        assertEquals(30, total);
    }

    @Test
    void forwardedMessageIsNeverForwardedAgain() throws Exception {
        startCluster();
        String key = keyOwnedBy(2);
        Message fwd = new Message("SET", key, "x", true, null, null);
        assertEquals("OK", handlers.get(0).handle(fwd).status());
        assertEquals(Optional.of("x"), stores.get(0).get(key)); // stored locally on node 0, not sent on
        assertTrue(stores.get(2).get(key).isEmpty());
    }

    @Test
    void unreachableOwnerGivesNodeUnavailable() throws Exception {
        startCluster(2);
        Message response = handlers.get(0).handle(Message.getRequest(keyOwnedBy(2)));
        assertEquals(ErrorCode.NODE_UNAVAILABLE, response.code());
        // keys of the nodes that are up keep working
        assertEquals("OK", handlers.get(0).handle(Message.setRequest(keyOwnedBy(1), "v")).status());
    }

    @Test
    void errorsFromTheOwnerArePassedThrough() throws Exception {
        startCluster();
        Message response = handlers.get(0).handle(Message.getRequest(keyOwnedBy(1)));
        assertEquals(ErrorCode.NOT_FOUND, response.code());
    }

    @Test
    void invalidRequestsAreRejectedWithoutForwarding() throws Exception {
        startCluster(1, 2); // if anything were forwarded the answer would be NODE_UNAVAILABLE
        assertEquals(ErrorCode.KEY_EMPTY, handlers.get(0).handle(Message.getRequest("")).code());
        assertEquals(ErrorCode.KEY_TOO_LONG, handlers.get(0).handle(Message.getRequest("x".repeat(17))).code());
        assertEquals(ErrorCode.BAD_REQUEST, handlers.get(0).handle(new Message("DELETE", "a", null, null, null, null)).code());
        assertEquals(ErrorCode.BAD_REQUEST, handlers.get(0).handle(new Message("REPLICATE", "a", "v", null, null, null)).code());
    }

    private String keyOwnedBy(int id) {
        for (int i = 0; ; i++) {
            String key = "key" + i;
            if (partitioner.ownerOf(key) == id) {
                return key;
            }
        }
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static boolean contains(int[] ids, int id) {
        for (int x : ids) {
            if (x == id) return true;
        }
        return false;
    }
}
