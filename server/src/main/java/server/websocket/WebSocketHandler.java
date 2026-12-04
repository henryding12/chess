package server.websocket;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
import chess.InvalidMoveException;
import com.google.gson.Gson;
import dataaccess.AuthDAO;
import dataaccess.DataAccessException;
import dataaccess.GameDAO;
import exceptions.BadRequestException;
import exceptions.UnauthorizedException;
import io.javalin.websocket.*;
import model.AuthData;
import model.GameData;
import org.eclipse.jetty.websocket.api.Session;
import org.jetbrains.annotations.NotNull;
import service.GameService;
import service.UserService;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.util.Objects;

public class WebSocketHandler implements WsConnectHandler, WsMessageHandler, WsCloseHandler {
    private final UserService userService;
    private final GameService gameService;

    public WebSocketHandler(UserService userService, GameService gameService) {
        this.userService = userService;
        this.gameService = gameService;
    }
    private final ConnectionManager connections = new ConnectionManager(){};

    @Override
    public void handleClose(@NotNull WsCloseContext wsCloseContext) throws Exception {
        System.out.println("WebSocket Closed.");
    }

    @Override
    public void handleConnect(@NotNull WsConnectContext wsConnectContext) throws Exception {
        System.out.println("WebSocket Connected.");
        wsConnectContext.enableAutomaticPings();
    }

    @Override
    public void handleMessage(@NotNull WsMessageContext wsMessageContext) throws Exception {

        Session session = wsMessageContext.session;

        try {
            UserGameCommand command = new Gson().fromJson(
                wsMessageContext.message(), UserGameCommand.class);


            String username = userService.getUsername(command.getAuthToken());

            switch (command.getCommandType()) {
                case CONNECT -> connect(session, username, command);
                case MAKE_MOVE -> {
                    MakeMoveCommand makeMoveCommand = new Gson().fromJson(wsMessageContext.message(), MakeMoveCommand.class);
                    makeMove(session, username, makeMoveCommand);
                }
                case LEAVE -> leaveGame(session, username, command);
                case RESIGN -> resign(session, username, command);
            }
        } catch (UnauthorizedException ex) {
            sendMessage(session, new ErrorMessage("Error: unauthorized"));
        } catch (BadRequestException ex ) {
            sendMessage(session, new ErrorMessage(ex.getMessage()));
        } catch (InvalidMoveException ex) {
            sendMessage(session, new ErrorMessage(ex.getMessage()));
        } catch (Exception ex) {
            ex.printStackTrace();
            sendMessage(session, new ErrorMessage("Error: " + ex.getMessage()));
        }
    }



    private void connect(Session session, String username, UserGameCommand gameCommand) throws DataAccessException, IOException, BadRequestException {
        Integer gameId = getGameId(gameCommand);
        GameData game = gameService.getGame(gameId);
        String gameName = game.gameName();
        String color = "";
        if (Objects.equals(username, game.whiteUsername())) {
            color = "white";
        } else if (Objects.equals(username, game.blackUsername())) {
            color = "black";
        }
        String message;
        if (color.isEmpty()) {
            message = String.format("%s joined as observer", username);
        } else {
            message = String.format("%s joined %s as player %s", username, gameName, color);
        }
        connections.add(gameId, session);
        var action = new LoadGameMessage(game);
        var notification = new NotificationMessage(message);
        sendMessage(session, action);
        connections.broadcast(gameId, session, notification);


    }

    private void makeMove(Session session, String username, MakeMoveCommand makeMoveCommand)
            throws BadRequestException, DataAccessException, InvalidMoveException, IOException {

        ChessMove move =  makeMoveCommand.getMove();
        Integer gameId = getGameId(makeMoveCommand);
        GameData gameData = gameService.makeMove(username, gameId, move);
        ChessGame game = gameData.game();

        var action = new LoadGameMessage(gameData);
        connections.broadcast(gameId, null, action);

        // move notification
        var moveMessage = String.format("%s moved %s to %s", username,
                toNotation(move.getStartPosition()), toNotation(move.getEndPosition()));
        connections.broadcast(gameId, session, new NotificationMessage(moveMessage));

        // check / checkmate / stalemate notification
        ChessGame.TeamColor nextTurn = game.getTeamTurn();
        String opponent;
        if (nextTurn == ChessGame.TeamColor.WHITE) {
            opponent = gameData.whiteUsername();
        } else {
            opponent = gameData.blackUsername();
        }

        String status = null;
        if (game.isInCheckmate(nextTurn)) {
            status = String.format("%s is in checkmate. Game over.", opponent);
        } else if (game.isInStalemate(nextTurn)) {
            status = "Stalemate. Game over.";
        } else if (game.isInCheck(nextTurn)) {
            status = String.format("%s is in check", opponent);
        }

        if (status != null) {
            connections.broadcast(gameId, null, new NotificationMessage(status));
        }


    }

    private void resign (Session session, String username, UserGameCommand command) throws IOException, BadRequestException, DataAccessException {
        GameData gameData = gameService.getGame(getGameId(command));
        // observer can't resign
        if (!Objects.equals(username, gameData.whiteUsername()) && !Objects.equals(username, gameData.blackUsername())) {
            throw new BadRequestException("Error: observer can't resign");
        }
        // game is already over, can't resign
        if (gameData.game().isGameOver()) {
            throw new BadRequestException("Error: game already over, can't resign");
        }

        gameService.setGameOver(getGameId(command));
        var message = String.format("%s has resigned", username);
        var notification = new NotificationMessage(message);
        connections.broadcast(getGameId(command), null, notification);
    }

    private void leaveGame(Session session, String username, UserGameCommand command) throws BadRequestException, IOException, DataAccessException {
        Integer gameId = getGameId(command);
        GameData gameData = gameService.getGame(gameId);
        connections.remove(gameId, session);
        if (Objects.equals(username, gameData.whiteUsername()) || Objects.equals(username, gameData.blackUsername())) {
            gameService.leaveGame(command.getAuthToken(), gameId);
        }
        var message = String.format("%s has left the game", username);
        var notification = new NotificationMessage(message);
        connections.broadcast(gameId, session, notification);


    }

    private void sendMessage(Session session, ServerMessage serverMessage) throws IOException {
        session.getRemote().sendString(serverMessage.toString());
    }

    private Integer getGameId(UserGameCommand command) throws BadRequestException {
        Integer gameId = command.getGameID();
        if (gameId == null) {
            throw new BadRequestException("Error: invalid gameId");
        }
        return gameId;
    }

    // converts a position like row 2, col 1 into "a2"
    private String toNotation(ChessPosition position) {
        char col = (char) ('a' + position.getColumn() - 1);
        return "" + col + position.getRow();
    }






}
