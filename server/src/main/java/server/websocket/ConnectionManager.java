package server.websocket;

import org.eclipse.jetty.websocket.api.Session;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionManager {
    public final ConcurrentHashMap<Integer, Set<Session>> connections = new ConcurrentHashMap<>();

    public void add(Integer gameId, Session session) {
        Set<Session> sessions = connections.get(gameId);
        if (sessions == null) {
            Set<Session> newSession = ConcurrentHashMap.newKeySet();
            newSession.add(session);
            connections.put(gameId, newSession);
        } else {
            sessions.add(session);
        }

    }

    public void remove(Integer gameId, Session session) {
        Set<Session> sessions = connections.get(gameId);
        if (sessions == null) {
            return;
        }
        sessions.remove(session);
    }

    public void broadcast(Integer gameId, Session excludeSession, ServerMessage serverMessage) throws IOException {
        String msg = serverMessage.toString();
        Set<Session> sessions = connections.get(gameId);
        if (sessions == null) {
            return;
        }
        for (Session s : sessions) {
            if (s.isOpen()) {
                if (!s.equals(excludeSession)) {
                    s.getRemote().sendString(msg);
                }
            }

        }
    }
}
