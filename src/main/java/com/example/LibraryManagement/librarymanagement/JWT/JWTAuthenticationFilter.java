package com.example.LibraryManagement.librarymanagement.JWT;

import com.example.LibraryManagement.librarymanagement.Service.JWTService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JWTAuthenticationFilter extends OncePerRequestFilter {

    @Autowired
    private JWTService jwtService;

    @Autowired
    private UserDetailsService userDetailsService;

    //OnceperRF kaa use basically async ke one request ke liye verify it.
    //this is the main class, jwt service is the implementation of the methods used in this class
    //Steps :-
    //i). getHeader which will be in the form of Bearer abcd.efgh.ijkl  // header.Claims.signature(secretKey)
    //ii). we store bearer in a variable like s=s.substring(7)  //bearer length is 7.
    //iii). Extract the username (btw payload contains username and otherdetails)
    //iv). Get the username by using username using derived query method.
    //v). validate the token (signature, expiry, not logged out).
    //vi). Check the account is still allowed to log in (not blocked by admin).
    //vii). Load the user and create the authentication with userRoles, then set it.
    // If any step fails we simply don't authenticate; Spring Security then answers 401 for protected urls.

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String jwtToken = authHeader.substring(7);
        final String email;

        try {
            email = jwtService.extractEmail(jwtToken);
        } catch (Exception e) {
            // token invalid ya expired hai, ignore and move on
            filterChain.doFilter(request, response);
            return;
        }

        if (email != null && SecurityContextHolder.getContext().getAuthentication() == null) {

            UserDetails userDetails;
            try {
                userDetails = userDetailsService.loadUserByUsername(email);
            } catch (UsernameNotFoundException e) {
                // user was deleted after the token was issued
                filterChain.doFilter(request, response);
                return;
            }

            boolean accountActive = userDetails.isAccountNonLocked() && userDetails.isEnabled();

            if (accountActive && jwtService.isTokenValid(jwtToken, userDetails)) {
                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }
        filterChain.doFilter(request, response);
    }
}
