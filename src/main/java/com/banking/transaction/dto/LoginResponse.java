
package com.banking.transaction.dto;

public class LoginResponse {

    private String token;
    private String tokenType;
    private String email;
    private String role;
    private Long customerId;

    public LoginResponse(
            String token,
            String email,
            String role,
            Long customerId) {

        this.token = token;
        this.tokenType = "Bearer";
        this.email = email;
        this.role = role;
        this.customerId = customerId;
    }

    public String getToken() {
        return token;
    }

    public String getTokenType() {
        return tokenType;
    }

    public String getEmail() {
        return email;
    }

    public String getRole() {
        return role;
    }

    public Long getCustomerId() {
        return customerId;
    }
}
