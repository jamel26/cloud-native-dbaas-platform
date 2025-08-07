package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {}
