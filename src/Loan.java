package com.library.model;

import java.time.LocalDate;

/**
 * Represents a loan transaction linking a Member to a Book.
 */
public class Loan {

    public enum LoanStatus { ACTIVE, RETURNED, OVERDUE }

    private int loanId;
    private int memberId;
    private int bookId;
    private LocalDate loanDate;
    private LocalDate dueDate;
    private LocalDate returnDate;
    private LoanStatus loanStatus;

    // Denormalized display fields (populated via JOIN queries)
    private String memberName;
    private String bookTitle;

    public Loan() {}

    public Loan(int memberId, int bookId) {
        this.memberId = memberId;
        this.bookId = bookId;
        this.loanDate = LocalDate.now();
        this.dueDate = LocalDate.now().plusDays(14); // 2-week loan period
        this.loanStatus = LoanStatus.ACTIVE;
    }

    // Getters & Setters
    public int getLoanId()                           { return loanId; }
    public void setLoanId(int loanId)                 { this.loanId = loanId; }

    public int getMemberId()                          { return memberId; }
    public void setMemberId(int memberId)              { this.memberId = memberId; }

    public int getBookId()                            { return bookId; }
    public void setBookId(int bookId)                  { this.bookId = bookId; }

    public LocalDate getLoanDate()                    { return loanDate; }
    public void setLoanDate(LocalDate loanDate)        { this.loanDate = loanDate; }

    public LocalDate getDueDate()                     { return dueDate; }
    public void setDueDate(LocalDate dueDate)          { this.dueDate = dueDate; }

    public LocalDate getReturnDate()                  { return returnDate; }
    public void setReturnDate(LocalDate returnDate)    { this.returnDate = returnDate; }

    public LoanStatus getLoanStatus()                 { return loanStatus; }
    public void setLoanStatus(LoanStatus loanStatus)   { this.loanStatus = loanStatus; }

    public String getMemberName()                     { return memberName; }
    public void setMemberName(String memberName)       { this.memberName = memberName; }

    public String getBookTitle()                      { return bookTitle; }
    public void setBookTitle(String bookTitle)         { this.bookTitle = bookTitle; }

    @Override
    public String toString() {
        return String.format("Loan[id=%d, member=%s, book='%s', dueDate=%s, status=%s]",
                loanId, memberName != null ? memberName : memberId,
                bookTitle != null ? bookTitle : bookId, dueDate, loanStatus);
    }
}
