package com.notrotmg.protocol.clienttoserver;

/** Requests the caster's rewind; all saved state and eligibility stay on the server. */
public record CastTimeReversalCommand() implements ClientCommand {
}
