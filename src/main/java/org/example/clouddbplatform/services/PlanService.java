// src/main/java/org/example/clouddbplatform/services/PlanService.java
package org.example.clouddbplatform.services;

import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.Plan;

import java.io.IOException;
import java.util.List;

public interface PlanService {

    // CRUD
    Plan createPlan(Plan plan);
    Plan updatePlan(Long id, Plan updated);
    void deletePlan(Long id);
    List<Plan> getAllPlans();
    Plan getPlanById(Long id);

    // Helpers
    Plan getCurrentPlanForInstance(DBinstance instance);
    double resolveOverageCpuPrice(Plan plan);
    double resolveOverageRamPrice(Plan plan);
    double resolveOverageStoragePrice(Plan plan);

    /** Provision a new DB instance from a plan. Also creates the initial (prorated) invoice. */
    DBinstance provisionInstanceFromPlan(Long planId, DBinstance seed) throws IOException;

    /**
     * Change an instance's plan.
     * If chargeProratedNow=true, closes the current period with a prorated invoice for the old plan.
     */
    DBinstance changeInstancePlan(Long instanceId, Long newPlanId, boolean chargeProratedNow);
}
