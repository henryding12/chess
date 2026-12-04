package websocket.messages;

import chess.ChessGame;
import com.google.gson.Gson;
import model.GameData;

public class LoadGameMessage extends ServerMessage{
    private final GameData gameData;
    public LoadGameMessage(GameData gameData) {
        super(ServerMessageType.LOAD_GAME);
        this.gameData = gameData;
    }

    public String toString() {
        return new Gson().toJson(this);
    }

    public GameData getGameData() {
        return gameData;
    }
}
