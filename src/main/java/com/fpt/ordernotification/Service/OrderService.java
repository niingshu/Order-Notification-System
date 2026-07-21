import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class OrderService {
    @Autowired
    OrdersRepository ordersRepository;
    
    public createOrder() {
        // kiem tra user id co dung ko , co ton tai
        // neu ko ton tai thi tra loi cho user
        // neu ton tai thi insert vao table order

    }
}