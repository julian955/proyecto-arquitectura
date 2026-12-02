package ar.edu.uch.business;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface OrderRepository extends JpaRepository<PurchaseOrder,UUID>{}
