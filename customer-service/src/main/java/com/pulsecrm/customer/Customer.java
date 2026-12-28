package com.pulsecrm.customer;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
public class Customer {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @NotBlank
    private String name;
    private String email;
    private String phone;
    private String address;
    private String plan;
    private int usageDropPct;
    private int unpaidInvoices;
    private int ignoredOffers;
    private Integer churnScore;
    private String riskLevel;
    private Integer tenureMonths;
    private BigDecimal monthlyCharges;
    private String contractType;
    private String agentName;
    private String agentEmail;
    private Boolean predictionModelUsed;
    private String predictionSource;
    private Double modelProbability;
    private String sentimentLabel;
    private Double sentimentScore;
    private Double sentimentConfidence;
    @Column(length = 1000)
    private String predictionReasons;
    private Instant predictionUpdatedAt;

    public Customer() {}
    public Customer(String name, String email, String plan, int usageDropPct, int unpaidInvoices, int ignoredOffers) {
        this.name = name; this.email = email; this.plan = plan;
        this.usageDropPct = usageDropPct; this.unpaidInvoices = unpaidInvoices; this.ignoredOffers = ignoredOffers;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPlan() { return plan; }
    public void setPlan(String plan) { this.plan = plan; }
    public int getUsageDropPct() { return usageDropPct; }
    public void setUsageDropPct(int v) { this.usageDropPct = v; }
    public int getUnpaidInvoices() { return unpaidInvoices; }
    public void setUnpaidInvoices(int v) { this.unpaidInvoices = v; }
    public int getIgnoredOffers() { return ignoredOffers; }
    public void setIgnoredOffers(int v) { this.ignoredOffers = v; }
    public Integer getChurnScore() { return churnScore; }
    public void setChurnScore(Integer v) { this.churnScore = v; }
    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String v) { this.riskLevel = v; }
    public Integer getTenureMonths() { return tenureMonths; }
    public void setTenureMonths(Integer value) { this.tenureMonths = value; }
    public BigDecimal getMonthlyCharges() { return monthlyCharges; }
    public void setMonthlyCharges(BigDecimal value) { this.monthlyCharges = value; }
    public String getContractType() { return contractType; }
    public void setContractType(String value) { this.contractType = value; }
    public String getAgentName() { return agentName; }
    public void setAgentName(String value) { this.agentName = value; }
    public String getAgentEmail() { return agentEmail; }
    public void setAgentEmail(String value) { this.agentEmail = value; }
    public Boolean getPredictionModelUsed() { return predictionModelUsed; }
    public void setPredictionModelUsed(Boolean value) { this.predictionModelUsed = value; }
    public String getPredictionSource() { return predictionSource; }
    public void setPredictionSource(String value) { this.predictionSource = value; }
    public Double getModelProbability() { return modelProbability; }
    public void setModelProbability(Double value) { this.modelProbability = value; }
    public String getSentimentLabel() { return sentimentLabel; }
    public void setSentimentLabel(String value) { this.sentimentLabel = value; }
    public Double getSentimentScore() { return sentimentScore; }
    public void setSentimentScore(Double value) { this.sentimentScore = value; }
    public Double getSentimentConfidence() { return sentimentConfidence; }
    public void setSentimentConfidence(Double value) { this.sentimentConfidence = value; }
    public String getPredictionReasons() { return predictionReasons; }
    public void setPredictionReasons(String value) { this.predictionReasons = value; }
    public Instant getPredictionUpdatedAt() { return predictionUpdatedAt; }
    public void setPredictionUpdatedAt(Instant value) { this.predictionUpdatedAt = value; }
}
