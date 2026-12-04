package client;

import chess.ChessMove;
import com.google.gson.Gson;
import jakarta.websocket.*;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;

public class WebSocketFacade extends Endpoint{
    Session session;
    ServerMessageObserver serverMessageObserver;

    public WebSocketFacade (String url, ServerMessageObserver serverMessageObserver) {
        try {
            url = url.replace("http", "ws");
            URI socketURI = new URI(url + "/ws");
            this.serverMessageObserver = serverMessageObserver;

            WebSocketContainer container = ContainerProvider.getWebSocketContainer();
            this.session = container.connectToServer(this, socketURI);

            //set message handler
            this.session.addMessageHandler(new MessageHandler.Whole<String>() {
              @Override
              public void onMessage(String message) {
                  try {
                      ServerMessage base = new Gson().fromJson(message, ServerMessage.class);
                      switch (base.getServerMessageType()) {
                          case LOAD_GAME -> {
                              LoadGameMessage loadGameMessage = new Gson().fromJson(message, LoadGameMessage.class);
                              serverMessageObserver.notify(loadGameMessage);
                          }
                          case NOTIFICATION -> {
                              NotificationMessage notificationMessage = new Gson().fromJson(message, NotificationMessage.class);
                              serverMessageObserver.notify(notificationMessage);
                          }
                          case ERROR -> {
                              ErrorMessage errorMessage = new Gson().fromJson(message, ErrorMessage.class);
                              serverMessageObserver.notify(errorMessage);
                          }
                      }
                  } catch (Exception e) {
                      e.printStackTrace();
                  }
                }
            });
        } catch (URISyntaxException e) {
            // may need to throw a different exception here
            throw new RuntimeException(e);
        } catch (DeploymentException e) {
            throw new RuntimeException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void onOpen(Session session, EndpointConfig endpointConfig) {
    }


    public void connect(String authToken, Integer gameId) {
        try {
            var command = new UserGameCommand(UserGameCommand.CommandType.CONNECT, authToken, gameId);
            this.session.getBasicRemote().sendText(new Gson().toJson(command));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void makeMove(String authToken, Integer gameId, ChessMove move) {
        try {
            var command = new MakeMoveCommand(UserGameCommand.CommandType.MAKE_MOVE, authToken, gameId, move);
            this.session.getBasicRemote().sendText(new Gson().toJson(command));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void leave(String authToken, Integer gameId) {
        try {
            var command = new UserGameCommand(UserGameCommand.CommandType.LEAVE, authToken, gameId);
            this.session.getBasicRemote().sendText(new Gson().toJson(command, UserGameCommand.class));

        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void resign(String authToken, Integer gameId) {
        try {
            var command = new UserGameCommand(UserGameCommand.CommandType.RESIGN, authToken, gameId);
            this.session.getBasicRemote().sendText(new Gson().toJson(command, UserGameCommand.class));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }



}
