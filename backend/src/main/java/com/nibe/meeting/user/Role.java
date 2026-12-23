package com.nibe.meeting.user;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "roles")
public class Role {

    public static final String USER = "USER";

    @Id
    private Short id;

    private String name;

    public String getName() {
        return name;
    }
}
