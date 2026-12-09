package com.notrotmg.protocol.clienttoserver;

/** Debug request that changes damage protection for the sending player only. */
public record SetGodModeCommand(boolean enabled) implements ClientCommand {
}
