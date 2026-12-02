package ar.edu.uch.business;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import static ar.edu.uch.business.OrderDtos.*;

@RestController
public class BusinessController {
 private final BusinessFacade facade; private final ProductRepository products;
 public BusinessController(BusinessFacade f,ProductRepository p){facade=f;products=p;}

 @GetMapping("/articulos") public ResponseEntity<List<Product>> list(){
   var result=facade.products();
   return ResponseEntity.ok().header("X-Catalog-Mode",result.readOnly()?"read-only":"primary").body(result.products());
 }

 record ProductRequest(String name,BigDecimal price,Integer stock,Long version){}
 @PostMapping("/articulos") @ResponseStatus(HttpStatus.CREATED) public Product create(@RequestBody ProductRequest r,HttpServletRequest req){
   requireAdmin(req); validateProduct(r,true);
   Product p=new Product();p.name=r.name().strip();p.price=r.price();p.stock=r.stock()==null?0:r.stock();return facade.createProduct(p);
 }

 @PatchMapping("/articulos/{id}") public Product update(@PathVariable Long id,@RequestBody ProductRequest r,HttpServletRequest req){
   requireAdmin(req); validateProduct(r,false);
   if(id<=0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"INVALID_PRODUCT_ID");
   return facade.updateProduct(id,r.name()==null?null:r.name().strip(),r.price(),r.stock(),r.version());
 }

 @PostMapping("/pedidos") @ResponseStatus(HttpStatus.CREATED)
 public OrderResponse createOrder(@RequestHeader("Idempotency-Key") String key,@RequestBody CreateOrderRequest body,HttpServletRequest req){
   return facade.create((String)req.getAttribute("userId"),key,body);
 }
 @GetMapping("/pedidos/{id}") public OrderResponse get(@PathVariable UUID id,HttpServletRequest req){
   var order=facade.get(id);
   if(!"ADMIN".equals(req.getAttribute("role")) && !Objects.equals(order.userId(),req.getAttribute("userId")))
     throw new ResponseStatusException(HttpStatus.NOT_FOUND);
   return order;
 }

 private void requireAdmin(HttpServletRequest req){if(!"ADMIN".equals(req.getAttribute("role"))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);}
 private void validateProduct(ProductRequest r,boolean create){
   if(r==null || (create && (r.name()==null || r.price()==null))) invalidProduct();
   if(r.name()!=null && (r.name().isBlank() || r.name().strip().length()>200)) invalidProduct();
   if(r.price()!=null && (r.price().signum()<0 || r.price().compareTo(new BigDecimal("9999999999.99"))>0 || r.price().stripTrailingZeros().scale()>2)) invalidProduct();
   if(r.stock()!=null && r.stock()<0) invalidProduct();
   if(!create && (r.version()==null || r.version()<0 || (r.name()==null && r.price()==null && r.stock()==null))) invalidProduct();
 }
 private void invalidProduct(){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"INVALID_PRODUCT_DATA");}
}
