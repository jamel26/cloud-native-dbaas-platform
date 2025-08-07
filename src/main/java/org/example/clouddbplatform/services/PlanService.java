package org.example.clouddbplatform.services;

import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.Plan;

import java.math.BigDecimal;
import java.util.List;

public interface PlanService {
    Plan createPlan(Plan plan);
    Plan updatePlan(Long id, Plan updated);
    void deletePlan(Long id);
    List<Plan> getAllPlans();
    Plan getPlanById(Long id);

    Plan getCurrentPlanForInstance(DBinstance instance);
    double resolveOverageCpuPrice(Plan plan);
    double resolveOverageRamPrice(Plan plan);
    double resolveOverageStoragePrice(Plan plan);
}
