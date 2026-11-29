package server.websocket;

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
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.util.Objects;

public class WebSocketHandler implements WsConnectHandler, WsMessageHandler, WsCloseHandler {
    private final AuthDAO authDAO;
    private final GameDAO gameDAO;

    public WebSocketHandler(AuthDAO authDAO, GameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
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
        int gameId = -1;
        Session session = wsMessageContext.session;

        try {
            UserGameCommand command = new Gson().fromJson(
                wsMessageContext.message(), UserGameCommand.class);
            gameId = command.getGameID();

            String username = getUsername(command.getAuthToken());
            connections.add(gameId, session);

            switch (command.getCommandType()) {
                case CONNECT -> connect(session, username, command);
//                case MAKE_MOVE -> makeMove(session, username, (MakeMoveCommand) command);
//                case LEAVE -> leaveGame(session username, (LeaveGameCommand) command);
//                case RESIGN -> resign(session, username, (ResignCommand) command);
            }
        } catch (UnauthorizedException ex) {
            sendMessage(session, gameId, new ErrorMessage("Error: unauthorized"));
        } catch (BadRequestException ex ) {
            sendMessage(session, gameId, new ErrorMessage(ex.getMessage()));
        } catch (Exception ex) {
            ex.printStackTrace();
            sendMessage(session, gameId, new ErrorMessage("Error: " + ex.getMessage()));
        }
    }


    private String getUsername(String authToken) throws DataAccessException, UnauthorizedException {
        if (authToken == null) {
            throw new UnauthorizedException("Error: unauthorized");
        }
        return authDAO.getAuth(authToken).username();
    }


    private void connect(Session session, String username, UserGameCommand gameCommand) throws DataAccessException, IOException, BadRequestException {
        Integer gameId = gameCommand.getGameID();
        if (gameId == null) {
            throw new BadRequestException("errorMessage: invalid gameId");
        }
        GameData game = gameDAO.getGame(gameId);
        String gameName = game.gameName();
        String color = "";
        if (Objects.equals(username, game.whiteUsername())) {
            color = "white";
        } else if (Objects.equals(username, game.blackUsername())) {
            color = "black";
        }

        connections.add(gameId, session);
        var message = String.format("%s joined %s as player %s", username, gameName, color);
        var action = new LoadGameMessage(game);
        var notification = new NotificationMessage(message);
        sendMessage(session,gameId, action);
        connections.broadcast(session, notification);


    }

    private void sendMessage(Session session, Integer gameId, ServerMessage serverMessage) throws IOException {
        session.getRemote().sendString(serverMessage.toString());
    }
}
