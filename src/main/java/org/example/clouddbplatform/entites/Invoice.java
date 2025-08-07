package org.example.clouddbplatform.entites;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@NoArgsConstructor
@Entity
@AllArgsConstructor
public class Invoice {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String number;

    @ManyToOne
    private User user; // ou Account, selon ton projet

    @ManyToOne
    private DBinstance instance;

    private LocalDateTime periodStart;
    private LocalDateTime periodEnd;

    private double total;
    private String currency = "TND";

    @Enumerated(EnumType.STRING)
    private InvoiceStatus status = InvoiceStatus.DUE;

    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime dueDate;
    private LocalDateTime paidAt;

    @Enumerated(EnumType.STRING)
    private BillingMode billingModeSnapshot;

    @Column(columnDefinition = "TEXT")
    private String planSnapshot; // Plan JSON serialisé (si billingMode = PACK)

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL)
    private List<InvoiceLine> lines;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public DBinstance getInstance() {
        return instance;
    }

    public void setInstance(DBinstance instance) {
        this.instance = instance;
    }

    public LocalDateTime getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(LocalDateTime periodStart) {
        this.periodStart = periodStart;
    }

    public LocalDateTime getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(LocalDateTime periodEnd) {
        this.periodEnd = periodEnd;
    }

    public double getTotal() {
        return total;
    }

    public void setTotal(double total) {
        this.total = total;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public void setStatus(InvoiceStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDateTime dueDate) {
        this.dueDate = dueDate;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public BillingMode getBillingModeSnapshot() {
        return billingModeSnapshot;
    }

    public void setBillingModeSnapshot(BillingMode billingModeSnapshot) {
        this.billingModeSnapshot = billingModeSnapshot;
    }

    public String getPlanSnapshot() {
        return planSnapshot;
    }

    public void setPlanSnapshot(String planSnapshot) {
        this.planSnapshot = planSnapshot;
    }

    public List<InvoiceLine> getLines() {
        return lines;
    }

    public void setLines(List<InvoiceLine> lines) {
        this.lines = lines;
    }
}
