package ar.edu.uch.business;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity
@Table(name="idempotency_records", uniqueConstraints=@UniqueConstraint(name="uk_idem_user_key",columnNames={"user_id","idempotency_key"}))
public class IdempotencyRecord {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(name="user_id",nullable=false) public String userId;
 @Column(name="idempotency_key",nullable=false) public String idempotencyKey;
 @Column(name="order_id",nullable=false) public UUID orderId;
 @Column(nullable=false) public Instant createdAt;
 public IdempotencyRecord(){}
 public IdempotencyRecord(String userId,String key,UUID orderId){this.userId=userId;this.idempotencyKey=key;this.orderId=orderId;this.createdAt=Instant.now();}
}
