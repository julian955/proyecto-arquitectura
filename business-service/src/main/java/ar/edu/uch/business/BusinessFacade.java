package ar.edu.uch.business;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import static ar.edu.uch.business.OrderDtos.*;
@Service
public class BusinessFacade {
 private final TransactionalOrderService orderService; private final ProductRepository products; private final CircuitBreakerFactory<?,?> cb;
 private final ReplicaCatalogRepository replica;
 private final ObservationRegistry observations;
 public BusinessFacade(TransactionalOrderService os,ProductRepository p,CircuitBreakerFactory<?,?> cb,ReplicaCatalogRepository replica,ObservationRegistry observations){orderService=os;products=p;this.cb=cb;this.replica=replica;this.observations=observations;}
 public record CatalogResult(List<Product> products, boolean readOnly) {}
 public CatalogResult products(){
   // Capture the parent before the Circuit Breaker can switch execution threads.
   var parent = observations.getCurrentObservation();
   return cb.create("businessDb").run(() -> catalogObservation(parent,"primary").observe(() -> new CatalogResult(products.findAll(),false)),ex->{
     try { return catalogObservation(parent,"replica").observeChecked(() -> new CatalogResult(replica.findAll(),true)); }
     catch(java.sql.SQLException failure){throw unavailable();}
   });
 }
 private Observation catalogObservation(Observation parent,String target){
   return Observation.createNotStarted("db.catalog.select",observations).parentObservation(parent)
      .lowCardinalityKeyValue("db.system.name","postgresql").lowCardinalityKeyValue("db.operation.name","SELECT")
      .lowCardinalityKeyValue("db.collection.name","products").lowCardinalityKeyValue("catalog.target",target);
 }
 public Product createProduct(Product p){return cb.create("businessDb").run(() -> products.save(p),ex->{throw unavailable();});}
 public Product updateProduct(Long id,String name,java.math.BigDecimal price,Integer stock,Long version){
   return cb.create("businessDb").run(() -> {
     Product p=products.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"PRODUCT_NOT_FOUND"));
     if(version!=null && p.version!=version) throw new ResponseStatusException(HttpStatus.CONFLICT,"VERSION_OBSOLETA");
     if(name!=null) p.name=name; if(price!=null) p.price=price; if(stock!=null) p.stock=stock;
     try { return products.saveAndFlush(p); } catch(org.springframework.orm.ObjectOptimisticLockingFailureException e){ throw new ResponseStatusException(HttpStatus.CONFLICT,"VERSION_OBSOLETA"); }
   },ex->{ if(ex instanceof ResponseStatusException r) throw r; throw unavailable();});
 }
 public OrderResponse create(String userId,String key,CreateOrderRequest req){
   return cb.create("businessDb").run(() -> orderService.create(userId,key,req),ex->{ if(ex instanceof ResponseStatusException r) throw r; throw unavailable();});
 }
 public OrderResponse get(UUID id){return cb.create("businessDb").run(() -> orderService.get(id),ex->{ if(ex instanceof ResponseStatusException r) throw r; throw unavailable();});}
 private ResponseStatusException unavailable(){return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"BUSINESS_DB_UNAVAILABLE");}
}
