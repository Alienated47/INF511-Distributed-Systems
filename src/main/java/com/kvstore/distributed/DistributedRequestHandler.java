package com.kvstore.distributed;

import com.kvstore.common.Config;
import com.kvstore.common.ErrorCode;
import com.kvstore.common.Message;
import com.kvstore.common.NodeAddress;
import com.kvstore.common.Validator;
import com.kvstore.server.RequestHandler;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Layer B: wraps the local handler and routes every request to the node that owns its key.
 *
 * - fwd:true                 -> already routed by another node: handle locally, never forward again (no loops).
 * - this node owns the key   -> handle locally.
 * - another node owns it     -> forward with fwd:true and pass its answer back unchanged.
 * - owner unreachable        -> NODE_UNAVAILABLE.
 *
 * The key is validated before forwarding so an invalid request never costs a network round trip.
 * REPLICATE is only accepted from other nodes (fwd:true); a client sending it gets BAD_REQUEST.
 */
public final class DistributedRequestHandler implements RequestHandler {

    private final RequestHandler local;
    private final Validator validator;
    private final Partitioner partitioner;
    private final PeerClient peers;
    private final List<NodeAddress> nodes;
    private final int selfId;

    public DistributedRequestHandler(RequestHandler local, Validator validator, Partitioner partitioner,
                                     PeerClient peers, List<NodeAddress> nodes, int selfId) {
        if (partitioner.nodeCount() != nodes.size()) {
            throw new IllegalArgumentException("Partitioner and node list disagree on the number of nodes");
        }
        this.local = local;
        this.validator = validator;
        this.partitioner = partitioner;
        this.peers = peers;
        this.nodes = List.copyOf(nodes);
        this.selfId = selfId;
    }

    public static DistributedRequestHandler from(Config config, RequestHandler local) {
        return new DistributedRequestHandler(
                local,
                Validator.from(config),
                new Partitioner(config.nodes().size()),
                new PeerClient(config.forwardTimeoutMs(), config.maxLineBytes()),
                config.nodes(),
                config.nodeId());
    }

    @Override
    public Message handle(Message request) {
        boolean forwarded = Boolean.TRUE.equals(request.fwd());
        if (forwarded) {
            return local.handle(request);
        }

        String op = request.op();
        if (!"GET".equals(op) && !"SET".equals(op)) {
            return Message.error(ErrorCode.BAD_REQUEST);
        }
        Optional<String> keyError = validator.validateKey(request.key());
        if (keyError.isPresent()) {
            return Message.error(keyError.get());
        }

        int owner = partitioner.ownerOf(request.key());
        if (owner == selfId) {
            return local.handle(request);
        }
        return forward(owner, request);
    }

    private Message forward(int owner, Message request) {
        Message routed = new Message(request.op(), request.key(), request.value(), true, null, null);
        NodeAddress target = nodes.get(owner);
        try {
            return peers.send(target, routed);
        } catch (IOException e) {
            System.err.println("[node-" + selfId + "] node-" + owner + " (" + target + ") unavailable: " + e.getMessage());
            return Message.error(ErrorCode.NODE_UNAVAILABLE);
        }
    }
}
