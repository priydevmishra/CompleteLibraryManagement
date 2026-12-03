package com.example.LibraryManagement.librarymanagement.DTO.RequestDTO;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class CollectMembershipRequestDTO {
    /** How many months the student pays for. Leave out to collect everything that is due now. */
    private Integer months;
}
