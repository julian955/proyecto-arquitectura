package ar.edu.uch.business;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
@Repository
public class DbLockRepository {
 private final EntityManager em;
 public DbLockRepository(EntityManager em){this.em=em;}
 public void lockIdempotencyKey(String userId,String key){
   em.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:v))")
     .setParameter("v",userId+":"+key).getSingleResult();
 }
}
