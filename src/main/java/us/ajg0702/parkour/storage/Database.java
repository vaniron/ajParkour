package us.ajg0702.parkour.storage;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The plugin's SQLite file. One connection, used only from one worker thread:
 * writes are queued and never block the server thread, reads wait for the queue.
 */
public final class Database implements AutoCloseable {

    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    private static final String[] SCHEMA = {
            "create table if not exists players ("
                    + "uuid text primary key, name text, material text, games_played integer not null default 0)",
            "create table if not exists highscores ("
                    + "player text not null, area text not null, score integer not null, time integer not null, "
                    + "achieved_at integer not null, primary key (player, area))",
            "create table if not exists runs ("
                    + "id integer primary key autoincrement, player text not null, area text not null, "
                    + "score integer not null, time integer not null, ended_at integer not null)",
            "create index if not exists runs_ended_at on runs (ended_at)",
            "create table if not exists reward_cooldowns ("
                    + "player text not null, reward text not null, last_at integer not null, "
                    + "primary key (player, reward))",
            "create table if not exists active_blocks ("
                    + "world text not null, x integer not null, y integer not null, z integer not null, "
                    + "primary key (world, x, y, z))",
    };

    private final Connection connection;
    private final ExecutorService executor;
    private final Logger logger;

    public Database(Path file, Logger logger) throws SQLException {
        this.logger = logger;
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite JDBC driver is not available", e);
        }
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("pragma journal_mode=WAL");
            st.execute("pragma synchronous=NORMAL");
            for (String ddl : SCHEMA) {
                st.execute(ddl);
            }
        }
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ajParkour-db");
            t.setDaemon(true);
            return t;
        });
    }

    /** Queues a write. Failures are logged, never thrown at the caller. */
    public void execute(String sql, Object... params) {
        submit(() -> {
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                bind(ps, params);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Database write failed: " + sql, e);
            }
        });
    }

    /** Queues arbitrary work (small file writes) behind the pending database writes. */
    public void submit(Runnable task) {
        try {
            executor.execute(task);
        } catch (RejectedExecutionException e) {
            logger.warning("Database is already closed, dropping a queued task.");
        }
    }

    /** Runs a query after all queued writes and waits for the rows. */
    public <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) {
        try {
            return executor.submit(() -> {
                List<T> rows = new ArrayList<>();
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    bind(ps, params);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            rows.add(mapper.map(rs));
                        }
                    }
                }
                return rows;
            }).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while reading the database", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Database read failed: " + sql, e.getCause());
        }
    }

    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }

    /** Waits for queued writes to finish, then closes the file. */
    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(15, TimeUnit.SECONDS)) {
                logger.warning("Database writes did not finish within 15 seconds; some data may be lost.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            connection.close();
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Could not close the database cleanly", e);
        }
    }
}
