package com.ecom.servicelocations.read;

import com.ecom.servicelocations.model.RentalStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "rental_vue")
public class RentalView {

    @Id
    @Column(name = "rental_id")
    private Long rentalId;

    private Long vehicleId;
    private String userEmail;
    private Long userId;
    private String userName;

    private String vehicleType;
    private String vehicleImmatriculation;
    private String vehicleStatut;
    private int vehicleAutonomieKm;

    private Long stationDepart;
    private String stationDepartName;
    private Long stationArrive;
    private String stationArriveName;

    private RentalStatus statut;

    private LocalDateTime dateDebut;
    private LocalDateTime dateFin;
    private Double kmParcourus;
    private BigDecimal montant;

    public RentalView() {
    }

    public RentalView(Long rentalId) {
        this.rentalId = rentalId;
    }

    public Long getRentalId() { return rentalId; }
    public void setRentalId(Long rentalId) { this.rentalId = rentalId; }
    public Long getVehicleId() { return vehicleId; }
    public void setVehicleId(Long vehicleId) { this.vehicleId = vehicleId; }
    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public String getVehicleImmatriculation() { return vehicleImmatriculation; }
    public void setVehicleImmatriculation(String vehicleImmatriculation) { this.vehicleImmatriculation = vehicleImmatriculation; }
    public String getVehicleStatut() { return vehicleStatut; }
    public void setVehicleStatut(String vehicleStatut) { this.vehicleStatut = vehicleStatut; }
    public int getVehicleAutonomieKm() { return vehicleAutonomieKm; }
    public void setVehicleAutonomieKm(int vehicleAutonomieKm) { this.vehicleAutonomieKm = vehicleAutonomieKm; }
    public Long getStationDepart() { return stationDepart; }
    public void setStationDepart(Long stationDepart) { this.stationDepart = stationDepart; }
    public String getStationDepartName() { return stationDepartName; }
    public void setStationDepartName(String stationDepartName) { this.stationDepartName = stationDepartName; }
    public Long getStationArrive() { return stationArrive; }
    public void setStationArrive(Long stationArrive) { this.stationArrive = stationArrive; }
    public String getStationArriveName() { return stationArriveName; }
    public void setStationArriveName(String stationArriveName) { this.stationArriveName = stationArriveName; }
    public RentalStatus getStatut() { return statut; }
    public void setStatut(RentalStatus statut) { this.statut = statut; }
    public LocalDateTime getDateDebut() { return dateDebut; }
    public void setDateDebut(LocalDateTime dateDebut) { this.dateDebut = dateDebut; }
    public LocalDateTime getDateFin() { return dateFin; }
    public void setDateFin(LocalDateTime dateFin) { this.dateFin = dateFin; }
    public Double getKmParcourus() { return kmParcourus; }
    public void setKmParcourus(Double kmParcourus) { this.kmParcourus = kmParcourus; }
    public BigDecimal getMontant() { return montant; }
    public void setMontant(BigDecimal montant) { this.montant = montant; }
}
