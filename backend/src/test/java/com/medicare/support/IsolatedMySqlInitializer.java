package com.medicare.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.datasource.AbstractDataSource;

/** The disposable server launcher supplies TEST_DB_SERVER_UUID from its own data/auto.cnf. */
public final class IsolatedMySqlInitializer implements ApplicationContextInitializer<GenericApplicationContext> {
    private static final Pattern URL = Pattern.compile("jdbc:mysql://127[.]0[.]0[.]1:([1-9][0-9]{0,4})/medicare_test");

    @Override
    public void initialize(GenericApplicationContext context) {
        var env = context.getEnvironment();
        String url = env.getRequiredProperty("TEST_DB_URL");
        String user = env.getRequiredProperty("TEST_DB_USERNAME");
        String password = env.getRequiredProperty("TEST_DB_PASSWORD");
        String uuid = env.getRequiredProperty("TEST_DB_SERVER_UUID");
        var match = URL.matcher(url);
        if (!match.matches() || !"medicare_test".equals(user) || password.isBlank()
                || !uuid.matches("[a-fA-F0-9]{8}(-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")
                || !url.equals(env.getProperty("spring.datasource.url"))
                || !user.equals(env.getProperty("spring.datasource.username"))
                || !password.equals(env.getProperty("spring.datasource.password"))
                || !"validate".equals(env.getProperty("spring.jpa.hibernate.ddl-auto"))
                || env.containsProperty("spring.flyway.url") || env.containsProperty("spring.flyway.user")
                || env.containsProperty("spring.flyway.password") || env.containsProperty("spring.datasource.jndi-name")) {
            throw new IllegalStateException("Unsafe MySQL test configuration");
        }
        int port = Integer.parseInt(match.group(1));
        if (port == 3306 || port > 65535) {
            throw new IllegalStateException("A separate disposable MySQL port is required");
        }

        // Pin the actual datasource, including Flyway during authentication test setup.
        context.registerBean("dataSource", DataSource.class, () -> new AbstractDataSource() {
            @Override
            public Connection getConnection() throws SQLException {
                Connection connection = DriverManager.getConnection(url, user, password);
                try {
                    try (var statement = connection.createStatement();
                         var rs = statement.executeQuery("SELECT DATABASE(), @@port, @@server_uuid, VERSION()")) {
                        if (!rs.next() || !"medicare_test".equals(rs.getString(1)) || port != rs.getInt(2)
                                || !uuid.equalsIgnoreCase(rs.getString(3)) || !rs.getString(4).startsWith("8.")) {
                            throw new SQLException("Unexpected MySQL test instance");
                        }
                    }
                    return connection;
                } catch (SQLException | RuntimeException failure) {
                    connection.close();
                    throw failure;
                }
            }

            @Override
            public Connection getConnection(String username, String suppliedPassword) throws SQLException {
                throw new SQLFeatureNotSupportedException("Test connection overrides are disabled");
            }
        });
    }
}
