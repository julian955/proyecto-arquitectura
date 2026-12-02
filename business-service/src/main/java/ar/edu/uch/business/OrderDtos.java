package ar.edu.uch.business;
import java.math.BigDecimal;
import java.util.*;
public final class OrderDtos {
 private OrderDtos(){}
 public record ItemRequest(Long productId,int quantity){}
 public record CreateOrderRequest(List<ItemRequest> items){}
 public record ItemResponse(Long productId,String name,int quantity,BigDecimal unitPrice){}
 public record OrderResponse(UUID orderId,String userId,BigDecimal total,List<ItemResponse> items){}
}
