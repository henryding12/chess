package client;

import chess.*;
import model.AuthData;
import model.GameData;
import model.UserData;
import ui.BoardRenderer;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.util.*;

import static java.lang.System.out;
import static ui.EscapeSequences.RESET_TEXT_COLOR;
import static ui.EscapeSequences.SET_TEXT_COLOR_BLUE;

public class ChessClient implements ServerMessageObserver {

    private final String serverUrl;
    private State state;
    private final ServerFacade serverFacade;
    private final WebSocketFacade ws;
    private AuthData authData;
    private List<GameData> gameList = List.of();
    private Integer gameId;
    private GameData currentGame;
    private ChessGame.TeamColor currentColor;

    public ChessClient(String serverUrl) {
        this.serverUrl = serverUrl;
        serverFacade = new ServerFacade(serverUrl);
        ws = new WebSocketFacade(serverUrl, this);
        state = State.SIGNEDOUT;
    }

    public String help() {
        if (state == State.SIGNEDOUT) {
            return """
                    - register <username> <password> <email>
                    - login <username> <password>
                    - help
                    - quit
                    """;
        }
        if (state == State.INGAME) {
            return """
                    - move <start position, end position, promotion (q/r/n/b)>
                    - resign
                    - redraw
                    - highlight <square>
                    - leave
                    - help
                    """;
        }
        return """
                - list
                - create <gameName>
                - join <game#, color(WHITE|BLACK)>
                - observe <game#>
                - logout
                - help
                - quit
                """;
    }

    public String eval(String input) {
        try {
            String[] tokens = input.toLowerCase().split(" ");
            String cmd = (tokens.length > 0) ? tokens[0] : "help";
            String[] params = Arrays.copyOfRange(tokens, 1, tokens.length);
            if (state == State.SIGNEDOUT) {
                return preLoginHandler(tokens, cmd, params);
            } else if (state == State.INGAME) {
                return inGameHandler(tokens, cmd, params);
            } else {
                return postLoginHandler(tokens, cmd, params);
            }
        } catch (ResponseException e) {
            return switch (e.getStatus()) {
                case 400 -> "Bad request: missing inputs";
                case 401 -> "Unauthorized: check username/password";
                case 403 -> "Forbidden: something is already taken, use something else";
                default -> "Server Error:" + e.getMessage();
            };
        } catch (Exception e) {
            return "Server Error" + e.getMessage();
        }
    }

    private String preLoginHandler(String[] tokens,String cmd, String[] params) throws Exception {
        return switch(cmd) {
            case "register" -> register(params);
            case "login" -> login(params);
            case "quit" -> "quit";
            default -> help();
        };
    }

    private String postLoginHandler(String[] tokens, String cmd, String[] params) throws Exception {
        return switch(cmd) {
            case "list" -> listGames();
            case "create" -> create(params);
            case "join" -> joinGame(params);
            case "observe" -> observe(params);
            case "logout" -> logout(params);
            case "quit" -> "quit";
            default -> help();
        };
    }

    private String inGameHandler(String[] tokens, String cmd, String[] params) throws Exception {
        return switch(cmd) {
            case "move" -> makeMove(params);
            case "leave" -> leaveGame();
            case "highlight" -> highlight(params);
            case "resign" -> resign();
            case "redraw" -> redraw();
            default -> help();
        };
    }

    private String register(String[] params) throws Exception {
        if (params.length != 3) {
            return "Missing a parameter, please make sure you filled everything in correctly.";
        }
        authData = serverFacade.register(new UserData(params[0], params[1], params[2]));
        state = State.SIGNEDIN;
        return "Signed in!";
    }

    private String login(String[] params) throws Exception {
        if (params.length != 2) {
            return "Missing a parameter, please make sure you filled everything in correctly.";
        }
        authData = serverFacade.login(new UserData(params[0], params[1], null));
        state = State.SIGNEDIN;
        return "Signing In!";
    }

    private String logout(String [] params) throws Exception {
        serverFacade.logout(authData);
        state = State.SIGNEDOUT;
        return "Logging Out!";
    }

    private String create(String[] params) throws Exception {
        if (params.length != 1) {
            return "Missing input, please make sure you have filled everything.";
        }
        serverFacade.createGame(params[0], authData);
        return "Created Game " + params[0];
    }

    private String listGames() throws Exception {
        state = State.SIGNEDIN;
        ListGamesResult gamesResult = serverFacade.listGames(authData);
        gameList = gamesResult.games();
        String result = "";
        if (gameList.isEmpty()) {
            return "No Games Yet.";
        } else {
            for (int i = 0; i < gameList.size(); i++) {
                String white;
                String black;
                var game = gameList.get(i);
                if (game.whiteUsername() == null) {
                    white = "None";
                } else {
                    white = game.whiteUsername();
                }
                if (game.blackUsername() == null) {
                    black = "None";
                } else {
                    black = game.blackUsername();
                }

                result = result + (i+1) + ". " + game.gameName() + " - " + "white: " + white + "  black:" + black;
                result = result + "\n";
            }
        }
        return result;
    }

    private String joinGame(String[] params) throws Exception {
        if (params.length != 2 ) {
            return "Invalid: Need both <game#> <color>";
        }
        int listId;
        try {
            listId = Integer.parseInt(params[0]);
        } catch(NumberFormatException e) {
            return "Game# needs to be a number.";
        }
        if (listId < 1 || listId > gameList.size()) {
            return "Invalid Game#: Run the command 'list' to see available game#s.";
        }
        String color = params[1].toUpperCase();
        if (!color.equals("BLACK") && !color.equals("WHITE")) {
            return "Invalid color: color needs to be either black or white.";
        }
        var game = gameList.get(listId - 1);
        gameId = game.gameID();
        serverFacade.joinGame(gameId, color, authData);
//        new BoardRenderer(game.game().getBoard(), ChessGame.TeamColor.valueOf(color));
        ws.connect(authData.authToken(), gameId);
        state = State.INGAME;
        return "Joined " + game.gameName() + " as player " + color;
    }

    private String observe(String[] params) throws Exception {
        if (params.length != 1) {
            return "Need an input of which game you want to observe. Use 'list' to see games.";
        }
        int listId;
        try {
            listId = Integer.parseInt(params[0]);
        } catch(NumberFormatException e) {
            return "Game# needs to be a number.";
        }
        if (listId < 1 || listId > gameList.size()) {
            return "Invalid Game#: Run the command 'list' to see available game#s.";
        }

        var gameData = gameList.get(listId - 1);
        gameId = gameData.gameID();
        ws.connect(authData.authToken(), gameId);
//        new BoardRenderer(game.game().getBoard(), ChessGame.TeamColor.WHITE);
        state = State.INGAME;
        return "Observing game " + gameData.gameName();
    }

    private String makeMove(String[] params) throws InvalidMoveException {

        if (params.length != 2 && params.length != 3) {
            return "Need a start and an end position.";
        }
        ChessPiece.PieceType promotion = null;
        if (params.length == 3) {
            switch(params[2]) {
                case "q" -> promotion = ChessPiece.PieceType.QUEEN;
                case "r" -> promotion = ChessPiece.PieceType.ROOK;
                case "n" -> promotion = ChessPiece.PieceType.KNIGHT;
                case "b" -> promotion = ChessPiece.PieceType.BISHOP;
                default -> throw new InvalidMoveException("Error: promotion needs to be q/r/n/b");
            }
        }
        ChessPosition startPosition = toChessPosition(params[0]);
        ChessPosition endPosition = toChessPosition(params[1]);
        ws.makeMove(authData.authToken(), gameId, new ChessMove(startPosition, endPosition, promotion));

        return "";

    }

    private String leaveGame() {
        ws.leave(authData.authToken(), gameId);
        state = State.SIGNEDIN;
        currentGame = null;
        return "You left the game.";
    }

    private String resign() {
        out.println("Confirm resignation y/n");
        Scanner scanner = new Scanner(System.in);
        String token = scanner.nextLine().toLowerCase();
        if (token.equals("n")) {
            return "Cancelled resignation.";
        } else if (token.equals("y")) {
            ws.resign(authData.authToken(), gameId);
            return "You resigned the game.";
        } else {
            return "Didn't enter (y/n). Try again.";
        }

    }

    private String redraw() {
        if (currentGame == null) {
            return "No game to draw board yet.";
        }
        new BoardRenderer(currentGame.game().getBoard(), currentColor);
        return "";
    }

    private String highlight(String[] params) throws InvalidMoveException {
        if (params.length != 1) {
            return "Need highlight square.";
        }
        if (currentGame == null) {
            return "No game loaded yet.";
        }
        ChessPosition pos = toChessPosition(params[0]);
        ChessGame game = currentGame.game();

        if(game.getBoard().getPiece(pos) == null) {
            return "No piece at " + params[0];
        }

        Collection<ChessMove> moves = game.validMoves(pos);
        Collection<ChessPosition> chessPositions = new ArrayList<>();
        for (ChessMove move : moves) {
            chessPositions.add(move.getEndPosition());
        }
        new BoardRenderer(game.getBoard(), currentColor, pos, chessPositions);
        return "";
    }

    private ChessPosition toChessPosition(String pos) throws InvalidMoveException {
        int col;
        int row;
        col = pos.charAt(0) - 'a' + 1;
        row = pos.charAt(1) - '0';
        if (col < 1 || col > 8) {
            // TODO: may need to change the Exception type
            throw new InvalidMoveException("Error: col needs to be between a - h");
        }
        if (row < 1 || row > 8) {
            throw new InvalidMoveException("Error: row needs to be between 1-8.");
        }
        return new ChessPosition(row, col);
    }


    @Override
    public void notify(ServerMessage serverMessage) {
        switch (serverMessage.getServerMessageType()) {
            case ServerMessage.ServerMessageType.LOAD_GAME -> {
                GameData gameData = ((LoadGameMessage) serverMessage).getGameData();
                ChessGame.TeamColor color;
                if (Objects.equals(gameData.whiteUsername(), authData.username())) {
                    color = ChessGame.TeamColor.WHITE;
                } else if (Objects.equals(gameData.blackUsername(), authData.username())) {
                    color = ChessGame.TeamColor.BLACK;
                } else {
                    color = ChessGame.TeamColor.WHITE;
                }
                out.print("\n");
                new BoardRenderer(gameData.game().getBoard(), color);
                currentGame = gameData;
                currentColor = color;
            }
            case NOTIFICATION -> {
                String message = ((NotificationMessage) serverMessage).getMessage();
                out.print(message);
            }
            case ERROR -> {
                String message = ((ErrorMessage) serverMessage).getMessage();
                out.print(message);
            }
            default -> {out.print(serverMessage.getServerMessageType());}
        }
        out.print(SET_TEXT_COLOR_BLUE + "\n" + ">>>" + RESET_TEXT_COLOR);
    }
}
