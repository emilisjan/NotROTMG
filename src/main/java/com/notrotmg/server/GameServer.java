package com.notrotmg.server;

import com.notrotmg.common.json.JacksonJsonCodec;
import com.notrotmg.domain.GameRules;
import com.notrotmg.domain.Position;
import com.notrotmg.domain.enemy.EnemyType;
import com.notrotmg.protocol.GameProtocol;
import com.notrotmg.protocol.clienttoserver.AttackInput;
import com.notrotmg.protocol.clienttoserver.ClientCommand;
import com.notrotmg.protocol.clienttoserver.CastTimeReversalCommand;
import com.notrotmg.protocol.clienttoserver.DropItemCommand;
import com.notrotmg.protocol.clienttoserver.EquipItemCommand;
import com.notrotmg.protocol.clienttoserver.JoinGameCommand;
import com.notrotmg.protocol.clienttoserver.PlayerInput;
import com.notrotmg.protocol.clienttoserver.SetGodModeCommand;
import com.notrotmg.protocol.clienttoserver.SpawnEnemyRequest;
import com.notrotmg.protocol.clienttoserver.UnequipItemCommand;
import com.notrotmg.protocol.clienttoserver.UndoCommand;
import com.notrotmg.protocol.servertoclient.CombatEvents;
import com.notrotmg.protocol.servertoclient.GameSnapshot;
import com.notrotmg.protocol.servertoclient.ServerMessage;
import io.javalin.Javalin;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsContext;
import io.javalin.websocket.WsErrorContext;
import io.javalin.websocket.WsMessageContext;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Javalin transport adapter for the authoritative game world. */
public final class GameServer implements AutoCloseable {
    private final String host;
    private final int port;
    private final JacksonJsonCodec jsonCodec;
    private final AuthoritativeGameWorld world;
    private final RateLimitingCommandProxy commandHandler;
    private final ClientRegistry clients;
    private final GameLoop gameLoop;
    private volatile GameSnapshot lastPublishedSnapshot;
    private Javalin application;

    public GameServer() {
        this(
                GameProtocol.HOST,
                GameProtocol.PORT,
                new JacksonJsonCodec(),
                new AuthoritativeGameWorld(),
                new ClientRegistry(GameProtocol.MAX_PLAYERS),
                new GameLoop(
                        GameRules.TICKS_PER_SECOND,
                        error -> System.err.println("Game-loop error: " + error.getMessage())
                )
        );
    }

    public GameServer(
            String host,
            int port,
            JacksonJsonCodec jsonCodec,
            AuthoritativeGameWorld world,
            ClientRegistry clients,
            GameLoop gameLoop
    ) {
        this.host = Objects.requireNonNull(host);
        this.port = port;
        this.jsonCodec = Objects.requireNonNull(jsonCodec);
        this.world = Objects.requireNonNull(world);
        this.commandHandler = new RateLimitingCommandProxy(createCommandHandler(this.world));
        this.clients = Objects.requireNonNull(clients);
        this.gameLoop = Objects.requireNonNull(gameLoop);
        this.lastPublishedSnapshot = world.snapshot();
    }

    private static GameCommandHandler createCommandHandler(AuthoritativeGameWorld world) {
        return new GameCommandHandler()
                .register(JoinGameCommand.class, (playerId, command) -> {
                    world.addPlayer(playerId, command.characterClass());
                    return inventoryResponse(world, playerId);
                })
                .register(PlayerInput.class, (playerId, input) -> {
                    world.acceptInput(playerId, input);
                    return Optional.empty();
                })
                .register(AttackInput.class, (playerId, input) -> {
                    world.acceptAttackInput(playerId, input);
                    return Optional.empty();
                })
                .register(SetGodModeCommand.class, (playerId, command) -> {
                    world.setGodMode(playerId, command.enabled());
                    return Optional.empty();
                })
                .register(CastTimeReversalCommand.class, (playerId, command) -> {
                    world.castTimeReversal(playerId);
                    return Optional.empty();
                })
                .register(EquipItemCommand.class, (playerId, command) -> {
                    world.equipItem(playerId, command.inventorySlot());
                    return inventoryResponse(world, playerId);
                })
                .register(UnequipItemCommand.class, (playerId, command) -> {
                    boolean changed = world.unequipItem(playerId, command.equipmentSlot());
                    return changed ? inventoryResponse(world, playerId) : Optional.empty();
                })
                .register(DropItemCommand.class, (playerId, command) -> {
                    boolean changed = world.dropItem(playerId, command.inventorySlot());
                    return changed ? inventoryResponse(world, playerId) : Optional.empty();
                })
                .register(SpawnEnemyRequest.class, (playerId, request) -> {
                    world.spawnEnemy(
                            EnemyType.REGULAR,
                            new Position(request.x(), request.y())
                    );
                    return Optional.empty();
                })
                .register(UndoCommand.class, (playerId, command) -> {
                    world.undoLastCommand();
                    return Optional.empty();
                });
    }

    private static Optional<ServerMessage> inventoryResponse(
            AuthoritativeGameWorld world,
            String playerId
    ) {
        return world.inventorySnapshot(playerId)
                .map(snapshot -> snapshot);
    }

    public synchronized void start() {
        if (application != null) {
            throw new IllegalStateException("Game server is already running");
        }

        application = Javalin.create(config -> {
            config.jetty.host = host;
            config.jetty.port = port;
            config.routes.get("/health", context -> {
                context.contentType("application/json");
                context.result(jsonCodec.encode(Map.of(
                        "status", "ok",
                        "players", clients.size()
                )));
            });
            config.routes.ws(GameProtocol.WEBSOCKET_PATH, websocket -> {
                websocket.onConnect(this::onConnect);
                websocket.onMessage(this::onMessage);
                websocket.onClose(this::onClose);
                websocket.onError(this::onError);
            });
        });
        application.start();
        gameLoop.start(this::tick);

        System.out.println(
                "Game server listening on ws://" + host + ":" + application.port()
                        + GameProtocol.WEBSOCKET_PATH
        );
    }

    private void onConnect(WsContext connection) {
        clients.register(connection).ifPresentOrElse(registration -> {
            System.out.println(
                    registration.playerId() + " connected ("
                            + registration.connectedClients() + "/" + GameProtocol.MAX_PLAYERS + ")"
            );
        }, () -> connection.closeSession(1013, "Server is full"));
    }

    private void onMessage(WsMessageContext connection) {
        clients.playerId(connection).ifPresent(playerId -> {
            try {
                ClientCommand command = jsonCodec.decode(connection.message(), ClientCommand.class);

                commandHandler.handle(playerId, command)
                        .ifPresent(response -> sendMessage(connection, response));
            } catch (RuntimeException exception) {
                System.err.println("Rejected client message: " + exception.getMessage());
            }
        });
    }

    private void onClose(WsCloseContext connection) {
        removeClient(connection);
    }

    private void onError(WsErrorContext connection) {
        removeClient(connection);
        System.err.println("WebSocket error: " + connection.error().getMessage());
    }

    private void removeClient(WsContext connection) {
        clients.unregister(connection).ifPresent(playerId -> {
            commandHandler.forgetPlayer(playerId);
            world.removePlayer(playerId);
            publishCurrentSnapshot(true);
            System.out.println(
                    playerId + " disconnected (" + clients.size() + "/" + GameProtocol.MAX_PLAYERS + ")"
            );
        });
    }

    private void tick() {
        GameSnapshot snapshot = world.tick();
        CombatEvents events = new CombatEvents(world.drainCombatEvents());
        publishSnapshot(snapshot, false);
        if (!events.events().isEmpty()) {
            for (WsContext connection : clients.connections()) {
                sendMessage(connection, events);
            }
        }
    }

    private void publishCurrentSnapshot(boolean force) {
        publishSnapshot(world.snapshot(), force);
    }

    private synchronized void publishSnapshot(GameSnapshot snapshot, boolean force) {
        if (!force && snapshot.equals(lastPublishedSnapshot)) {
            return;
        }

        for (WsContext connection : clients.connections()) {
            try {
                GameSnapshot clientSnapshot = snapshot.forPlayer(
                        clients.playerId(connection).orElse(null)
                );
                connection.send(jsonCodec.encode(clientSnapshot));
            } catch (RuntimeException exception) {
                System.err.println("Could not publish snapshot: " + exception.getMessage());
            }
        }
        lastPublishedSnapshot = snapshot;
    }

    private void sendMessage(WsContext connection, ServerMessage message) {
        try {
            connection.send(jsonCodec.encode(message));
        } catch (RuntimeException exception) {
            System.err.println("Could not send server message: " + exception.getMessage());
        }
    }

    @Override
    public synchronized void close() {
        gameLoop.close();
        if (application != null) {
            application.stop();
            application = null;
        }
    }
}
