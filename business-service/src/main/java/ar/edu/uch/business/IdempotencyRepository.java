package ar.edu.uch.business;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord,Long>{
 Optional<IdempotencyRecord> findByUserIdAndIdempotencyKey(String userId,String idempotencyKey);
}
