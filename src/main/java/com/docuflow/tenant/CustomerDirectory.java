package com.docuflow.tenant;

import java.util.UUID;

/** Read-only view of customers for other modules. */
public interface CustomerDirectory {

    Plan planOf(UUID customerId);
}
