package ar.edu.uch.business;
import jakarta.persistence.*;
import java.math.BigDecimal;
@Entity @Table(name="products")
public class Product {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false) public String name;
 @Column(nullable=false,precision=12,scale=2) public BigDecimal price;
 @Column(nullable=false) public int stock;
 @Version public long version;
 public Product(){}
}
