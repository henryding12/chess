package service;

import dataaccess.AuthDAO;
import dataaccess.DataAccessException;
import dataaccess.GameDAO;
import dataaccess.UserDAO;
import exceptions.AlreadyTakenException;
import exceptions.BadRequestException;
import exceptions.UnauthorizedException;
import model.AuthData;
import model.UserData;
import org.mindrot.jbcrypt.BCrypt;

import java.util.Objects;
import java.util.UUID;

public class UserService {
    private final UserDAO userDAO;
    private final AuthDAO authDAO;

    public UserService(UserDAO userDAO, AuthDAO authDAO) {
        this.userDAO = userDAO;
        this.authDAO = authDAO;
    }

    public AuthData register(UserData user) throws BadRequestException, AlreadyTakenException, DataAccessException {
        if (user.username() == null || user.email() == null || user.password() == null) {
            throw new BadRequestException("Error: bad request");
        }
        var result = userDAO.getUser(user.username());
        if (result != null) {
            throw new AlreadyTakenException("Error: already taken");
        }
        // store encrypted password
        String hash = BCrypt.hashpw(user.password(), BCrypt.gensalt());
        userDAO.createUser(new UserData(user.username(), hash, user.email()));

        String token = generateToken();
        AuthData authData = new AuthData(user.username(), token);
        authDAO.createAuth(authData);

        return authData;
    }

    public AuthData login(UserData user) throws BadRequestException, UnauthorizedException, DataAccessException {
        if (user.username() == null || user.password() == null) {
            throw new BadRequestException("Error: bad request");
        }
        var result = userDAO.getUser(user.username());
        // check encrypted password
        if (result == null || !BCrypt.checkpw(user.password(), result.password())) {
            throw new UnauthorizedException("Error: unauthorized");
        }
        String token = generateToken();
        AuthData authData = new AuthData(user.username(), token);
        authDAO.createAuth(authData);

        return authData;
    }

    public void logout(String token) throws UnauthorizedException, DataAccessException {
        AuthData result = authDAO.getAuth(token);
        if (result == null) {
            throw new UnauthorizedException("Error: unauthorized");
        }
        authDAO.deleteAuth(token);
    }

    public String getUsername(String authToken) throws UnauthorizedException, DataAccessException {
        AuthData auth = authDAO.getAuth(authToken);
        if (auth == null) {
            throw new UnauthorizedException("Error: unauthorized");
        }
        return auth.username();
    }

    private static String generateToken() {
        return UUID.randomUUID().toString();
    }
}

