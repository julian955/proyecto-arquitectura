package ar.edu.uch.business;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
@Entity @Table(name="orders")
public class PurchaseOrder {
 @Id public UUID id;
 @Column(nullable=false) public String userId;
 @Column(nullable=false) public Instant createdAt;
 @Column(nullable=false,precision=12,scale=2) public BigDecimal total;
 @OneToMany(mappedBy="order",cascade=CascadeType.ALL,orphanRemoval=true,fetch=FetchType.EAGER)
 public List<PurchaseOrderItem> items=new ArrayList<>();
 public PurchaseOrder(){}
}
