package ar.edu.uch.business;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import static ar.edu.uch.business.OrderDtos.*;

@Service
public class TransactionalOrderService {
 private final ProductRepository products; private final OrderRepository orders; private final IdempotencyRepository idem; private final DbLockRepository locks;
 public TransactionalOrderService(ProductRepository p,OrderRepository o,IdempotencyRepository i,DbLockRepository l){products=p;orders=o;idem=i;locks=l;}

 @Transactional
 public OrderResponse create(String userId,String key,CreateOrderRequest req){
   if(key==null || key.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"IDEMPOTENCY_KEY_REQUIRED");
   if(req.items()==null || req.items().isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"ITEMS_REQUIRED");
   locks.lockIdempotencyKey(userId,key);
   var previous=idem.findByUserIdAndIdempotencyKey(userId,key);
   if(previous.isPresent()) return toResponse(orders.findById(previous.get().orderId).orElseThrow());

   PurchaseOrder order=new PurchaseOrder(); order.id=UUID.randomUUID(); order.userId=userId; order.createdAt=Instant.now(); order.total=BigDecimal.ZERO;
   for(ItemRequest ir:req.items()){
     if(ir.quantity()<=0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"INVALID_QUANTITY");
     Product p=products.findById(ir.productId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"PRODUCT_NOT_FOUND"));
     if(products.decrementStock(p.id,ir.quantity())!=1) throw new ResponseStatusException(HttpStatus.CONFLICT,"STOCK_INSUFICIENTE");
     PurchaseOrderItem oi=new PurchaseOrderItem(); oi.order=order; oi.productId=p.id; oi.productName=p.name; oi.quantity=ir.quantity(); oi.unitPrice=p.price;
     order.items.add(oi); order.total=order.total.add(p.price.multiply(BigDecimal.valueOf(ir.quantity())));
   }
   orders.save(order);
   idem.save(new IdempotencyRecord(userId,key,order.id));
   return toResponse(order);
 }

 public OrderResponse get(UUID id){return orders.findById(id).map(this::toResponse).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));}
 private OrderResponse toResponse(PurchaseOrder o){
   return new OrderResponse(o.id,o.userId,o.total,o.items.stream().map(i -> new ItemResponse(i.productId,i.productName,i.quantity,i.unitPrice)).toList());
 }
}
