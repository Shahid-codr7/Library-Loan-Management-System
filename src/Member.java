package com.library.model;

import java.time.LocalDate;

/**
 * Represents a library member entity.
 */
public class Member {

    private int memberId;
    private String name;
    private String email;
    private String phone;
    private int activeLoans;
    private LocalDate registeredDate;

    public Member() {}

    public Member(String name, String email, String phone) {
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.activeLoans = 0;
        this.registeredDate = LocalDate.now();
    }

    // Getters & Setters
    public int getMemberId()                   { return memberId; }
    public void setMemberId(int memberId)       { this.memberId = memberId; }

    public String getName()                     { return name; }
    public void setName(String name)            { this.name = name; }

    public String getEmail()                    { return email; }
    public void setEmail(String email)          { this.email = email; }

    public String getPhone()                    { return phone; }
    public void setPhone(String phone)          { this.phone = phone; }

    public int getActiveLoans()                 { return activeLoans; }
    public void setActiveLoans(int activeLoans) { this.activeLoans = activeLoans; }

    public LocalDate getRegisteredDate()                    { return registeredDate; }
    public void setRegisteredDate(LocalDate registeredDate) { this.registeredDate = registeredDate; }

    @Override
    public String toString() {
        return String.format("Member[id=%d, name=%s, email=%s, activeLoans=%d]",
                memberId, name, email, activeLoans);
    }
}
