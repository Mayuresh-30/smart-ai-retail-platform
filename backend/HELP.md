# Read Me First

## Authentication configuration

The backend requires `SMART_RETAIL_JWT_SECRET` at startup. Supply a newly generated Base64-encoded random key containing at least 32 bytes through the environment or a secret manager; there is no source-controlled fallback. `SMART_RETAIL_JWT_EXPIRATION_MS` is optional and defaults to 900000 ms (15 minutes). Rotate the previously committed JWT secret in every environment and treat tokens signed by it as compromised.

Login failures are limited per normalized account and source IP. The configured defaults are five account attempts and twenty IP attempts per 15-minute window. Authenticated `POST /api/auth/logout` revokes the current session; `POST /api/auth/logout-all` revokes all sessions for the owner. There is no refresh-token endpoint; sign in again after access-token expiry.

Development and test profiles create the authentication tables through their existing Hibernate schema settings. Before deploying with a database whose schema is not automatically updated, apply `src/main/resources/db/manual/V1__auth_security_tables.sql`.

The following was discovered as part of building this project:

* The original package name 'com.smart-ai-retail-platform.backend' is invalid and this project uses 'com.smart_ai_retail_platform.backend' instead.

# Getting Started

### Reference Documentation
For further reference, please consider the following sections:

* [Official Apache Maven documentation](https://maven.apache.org/guides/index.html)
* [Spring Boot Maven Plugin Reference Guide](https://docs.spring.io/spring-boot/4.1.0/maven-plugin)
* [Create an OCI image](https://docs.spring.io/spring-boot/4.1.0/maven-plugin/build-image.html)
* [Spring Web](https://docs.spring.io/spring-boot/4.1.0/reference/web/servlet.html)
* [Spring Data JPA](https://docs.spring.io/spring-boot/4.1.0/reference/data/sql.html#data.sql.jpa-and-spring-data)
* [Spring Boot DevTools](https://docs.spring.io/spring-boot/4.1.0/reference/using/devtools.html)
* [Spring Security](https://docs.spring.io/spring-boot/4.1.0/reference/web/spring-security.html)

### Guides
The following guides illustrate how to use some features concretely:

* [Building a RESTful Web Service](https://spring.io/guides/gs/rest-service/)
* [Serving Web Content with Spring MVC](https://spring.io/guides/gs/serving-web-content/)
* [Building REST services with Spring](https://spring.io/guides/tutorials/rest/)
* [Accessing data with MySQL](https://spring.io/guides/gs/accessing-data-mysql/)
* [Accessing Data with JPA](https://spring.io/guides/gs/accessing-data-jpa/)
* [Securing a Web Application](https://spring.io/guides/gs/securing-web/)
* [Spring Boot and OAuth2](https://spring.io/guides/tutorials/spring-boot-oauth2/)
* [Authenticating a User with LDAP](https://spring.io/guides/gs/authenticating-ldap/)

### Maven Parent overrides

Due to Maven's design, elements are inherited from the parent POM to the project POM.
While most of the inheritance is fine, it also inherits unwanted elements like `<license>` and `<developers>` from the parent.
To prevent this, the project POM contains empty overrides for these elements.
If you manually switch to a different parent and actually want the inheritance, you need to remove those overrides.

