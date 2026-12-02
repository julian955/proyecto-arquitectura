package ar.edu.uch.business;
import jakarta.persistence.*;
import java.math.BigDecimal;
@Entity @Table(name="order_items")
public class PurchaseOrderItem {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="order_id",nullable=false) public PurchaseOrder order;
 @Column(nullable=false) public Long productId;
 @Column(nullable=false) public String productName;
 @Column(nullable=false) public int quantity;
 @Column(nullable=false,precision=12,scale=2) public BigDecimal unitPrice;
 public PurchaseOrderItem(){}
}
