package ar.edu.uch.business;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

@Repository
public class ReplicaCatalogRepository {
    private final String url;
    private final boolean enabled;
    private final Properties properties = new Properties();

    public ReplicaCatalogRepository(
            @Value("${DB_REPLICA_URL:jdbc:postgresql://localhost:5433/uch}") String url,
            @Value("${DB_USER:uch}") String user,
            @Value("${DB_PASSWORD:uch}") String password,
            @Value("${DB_REPLICA_ENABLED:true}") boolean enabled) {
        this.url = url;
        this.enabled = enabled;
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "2");
        properties.setProperty("socketTimeout", "3");
        properties.setProperty("options", "-c default_transaction_read_only=on");
    }

    public List<Product> findAll() throws SQLException {
        if (!enabled) throw new SQLException("Catalog replica disabled for this deployment");
        // Separate connection: never enlist the replica in a primary JPA transaction.
        try (var connection = DriverManager.getConnection(url, properties)) {
            connection.setReadOnly(true);
            try (var statement = connection.prepareStatement("SELECT id, name, price, stock, version FROM products ORDER BY id")) {
                statement.setQueryTimeout(2);
                try (var rows = statement.executeQuery()) {
                    var result = new ArrayList<Product>();
                    while (rows.next()) {
                        var product = new Product();
                        product.id = rows.getLong("id");
                        product.name = rows.getString("name");
                        product.price = rows.getBigDecimal("price");
                        product.stock = rows.getInt("stock");
                        product.version = rows.getLong("version");
                        result.add(product);
                    }
                    return result;
                }
            }
        }
    }
}
