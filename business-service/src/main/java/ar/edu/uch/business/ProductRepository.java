package ar.edu.uch.business;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface ProductRepository extends JpaRepository<Product,Long> {
 @Modifying
 @Query(value="UPDATE products SET stock = stock - :qty WHERE id = :id AND stock >= :qty",nativeQuery=true)
 int decrementStock(@Param("id") Long id,@Param("qty") int qty);
}
