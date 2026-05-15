package com.library.model;

/**
 * Represents a book entity in the library catalog.
 */
public class Book {

    public enum Status { AVAILABLE, LOANED, MAINTENANCE }

    private int bookId;
    private String isbn;
    private String title;
    private String author;
    private String genre;
    private Status status;
    private int publishedYear;

    public Book() {}

    public Book(String isbn, String title, String author, String genre, int publishedYear) {
        this.isbn = isbn;
        this.title = title;
        this.author = author;
        this.genre = genre;
        this.publishedYear = publishedYear;
        this.status = Status.AVAILABLE;
    }

    // Getters & Setters
    public int getBookId()                         { return bookId; }
    public void setBookId(int bookId)               { this.bookId = bookId; }

    public String getIsbn()                         { return isbn; }
    public void setIsbn(String isbn)                { this.isbn = isbn; }

    public String getTitle()                        { return title; }
    public void setTitle(String title)              { this.title = title; }

    public String getAuthor()                       { return author; }
    public void setAuthor(String author)            { this.author = author; }

    public String getGenre()                        { return genre; }
    public void setGenre(String genre)              { this.genre = genre; }

    public Status getStatus()                       { return status; }
    public void setStatus(Status status)            { this.status = status; }

    public int getPublishedYear()                   { return publishedYear; }
    public void setPublishedYear(int publishedYear) { this.publishedYear = publishedYear; }

    @Override
    public String toString() {
        return String.format("Book[id=%d, isbn=%s, title='%s', author=%s, status=%s]",
                bookId, isbn, title, author, status);
    }
}
