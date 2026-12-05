/**
 * Cross-cutting building blocks (errors, correlation IDs, API docs config) that
 * every module may use. Declared OPEN so its types are visible everywhere.
 */
@org.springframework.modulith.ApplicationModule(type = org.springframework.modulith.ApplicationModule.Type.OPEN)
package com.docuflow.shared;
