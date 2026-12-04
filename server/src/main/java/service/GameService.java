package service;

import chess.ChessGame;
import chess.ChessMove;
import chess.InvalidMoveException;
import dataaccess.AuthDAO;
import dataaccess.DataAccessException;
import dataaccess.GameDAO;
import exceptions.AlreadyTakenException;
import exceptions.BadRequestException;
import exceptions.UnauthorizedException;
import model.AuthData;
import model.GameData;

import java.util.List;
import java.util.Objects;

public class GameService {
    private final AuthDAO authDao;
    private final GameDAO gameDAO;

    public GameService(AuthDAO authDao, GameDAO gameDAO) {
        this.authDao = authDao;
        this.gameDAO = gameDAO;
    }

    public int createGame(String token, String gameName) throws UnauthorizedException, BadRequestException, DataAccessException {
        AuthData result = authDao.getAuth(token);
        if (result == null) {
            throw new UnauthorizedException("Error: unauthorized");
        } else if (gameName == null) {
            throw new BadRequestException("Error: bad request");
        }
        ChessGame game = new ChessGame();
        return gameDAO.addGame(gameName, game);
    }

    public List listGames(String token) throws UnauthorizedException, DataAccessException {
        AuthData result = authDao.getAuth(token);
        if (result == null) {
            throw new UnauthorizedException("Error: unauthorized");
        }
        return gameDAO.listGames();
    }

    public void joinGame(String token, String playerColor, int gameID)
            throws UnauthorizedException, BadRequestException, AlreadyTakenException,
    DataAccessException {
        AuthData getAuthResult = authDao.getAuth(token);
        if (getAuthResult == null) {
            throw new UnauthorizedException("Error: unauthorized");
        }
        GameData getGameResult = gameDAO.getGame(gameID);
        String username = getAuthResult.username();
        if ((!Objects.equals(playerColor, "WHITE") && !Objects.equals(playerColor, "BLACK"))
                || getGameResult == null || gameID == 0) {
            throw new BadRequestException("Error: bad request");
        }

        String currentPlayer;
        if (playerColor.equals("WHITE")) {
            currentPlayer = getGameResult.whiteUsername();
        } else {
            currentPlayer = getGameResult.blackUsername();
        }
        if (currentPlayer != null && !currentPlayer.equals(username)) {
            throw new AlreadyTakenException("Error: already taken");
        }

        gameDAO.updateGame(gameID, getAuthResult.username(), playerColor);
    }

    public GameData getGame(int gameID) throws BadRequestException, DataAccessException {
        GameData game = gameDAO.getGame(gameID);
        if (game == null) {
            throw new BadRequestException("Error: game not found");
        }
        return game;
    }

    public void leaveGame(String token, int gameId) throws DataAccessException, BadRequestException {
        String username = authDao.getAuth(token).username();
        GameData gameData = gameDAO.getGame(gameId);
        ChessGame.TeamColor color = getColor(gameData, username);
        GameData newGameData;
        if (Objects.equals(color, ChessGame.TeamColor.WHITE)) {
            gameDAO.updateGame(gameId, null, "WHITE");
        } else {
            gameDAO.updateGame(gameId, null, "BLACK");
        }

    }

    public GameData makeMove(String username, Integer gameId, ChessMove move) throws DataAccessException, InvalidMoveException, BadRequestException {
        GameData gameData = gameDAO.getGame(gameId);
        ChessGame chessGame = gameData.game();
        // check for color
        ChessGame.TeamColor color = getColor(gameData, username);

        if (chessGame.getTeamTurn() != color) {
            throw new BadRequestException("Error: not your turn");
        }

        chessGame.makeMove(move);
        gameDAO.updateChessGame(gameId, chessGame);

        return gameDAO.getGame(gameId);

    }

    public GameData setGameOver (Integer gameId) throws DataAccessException {
        ChessGame game = gameDAO.getGame(gameId).game();
        game.setGameOver();
        gameDAO.updateChessGame(gameId, game);
        return gameDAO.getGame(gameId);
    }

    private ChessGame.TeamColor getColor(GameData gameData, String username) throws BadRequestException {
        ChessGame.TeamColor color;
        if (Objects.equals(gameData.whiteUsername(), username)) {
            color = ChessGame.TeamColor.WHITE;
        } else if (Objects.equals(gameData.blackUsername(), username)) {
            color = ChessGame.TeamColor.BLACK;
        } else {
            throw new BadRequestException("Error: invalid username"); // not even a player in the game
        }
        return color;
    }

}
