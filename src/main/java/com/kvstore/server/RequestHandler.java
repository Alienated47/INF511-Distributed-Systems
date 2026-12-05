package com.kvstore.server;

import com.kvstore.common.Message;

/**
 * Turns one request into one response. This is the seam between layer A and layer B:
 * A provides {@link LocalRequestHandler} (validates and works on the local store).
 * B writes a DistributedRequestHandler that wraps it: if the message has fwd:true or this node owns the key,
 * call local.handle(request); otherwise forward to the owner and return its answer.
 * Implementations must be thread-safe: many client threads call handle() at the same time.
 */
@FunctionalInterface
public interface RequestHandler {
    Message handle(Message request);
}
