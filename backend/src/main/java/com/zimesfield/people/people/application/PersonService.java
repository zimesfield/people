package com.zimesfield.people.people.application;

import com.zimesfield.people.people.domain.Person;
import com.zimesfield.people.people.domain.PersonStatus;
import com.zimesfield.people.shared.identifier.Ulid;
import com.zimesfield.people.shared.identifier.UlidGenerator;
import com.zimesfield.people.tenancy.api.ValidatedTenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Locale;

@Service
public class PersonService {

    public static final String READ_PERMISSION = "employee.read.basic";
    public static final String CREATE_PERMISSION = "person.create";

    private final UlidGenerator ids;
    private final PersonReadPort people;
    private final PersonWritePort personWrites;

    public PersonService(UlidGenerator ids, PersonReadPort people, PersonWritePort personWrites) {
        this.ids = ids;
        this.people = people;
        this.personWrites = personWrites;
    }

    public Mono<Person> create(ValidatedTenantContext context, String firstName, String lastName,
                               String workEmail, String workPhone) {
        require(context, CREATE_PERMISSION);
        String email = workEmail == null ? null : workEmail.trim();
        if (email != null && !email.isEmpty()) {
            int at = email.lastIndexOf('@');
            email = email.substring(0, at + 1) + email.substring(at + 1).toLowerCase(Locale.ROOT);
        } else {
            email = null;
        }
        Ulid id = ids.next();
        Person person = new Person(id, new Ulid(context.tenantId()), firstName.strip(), lastName.strip(),
                email, workPhone == null ? null : workPhone.strip(), PersonStatus.ACTIVE);
        return personWrites.create(person, context.actorIssuer(), context.actorSubject(), context.requestId());
    }

    public Mono<Person> get(ValidatedTenantContext context, String id) {
        require(context, READ_PERMISSION);
        return people.findById(context.tenantId(), id)
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    public Flux<Person> list(ValidatedTenantContext context) {
        return list(context, 0, 50);
    }

    public Flux<Person> list(ValidatedTenantContext context, int page, int size) {
        require(context, READ_PERMISSION);
        if (page < 0 || size < 1 || size > 100) {
            return Flux.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page must be non-negative and size must be between 1 and 100"));
        }
        long offset = (long) page * size;
        return people.findAll(context.tenantId(), offset, size);
    }

    private void require(ValidatedTenantContext context, String permission) {
        if (!context.hasPermission(permission)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The required permission is not assigned: " + permission);
        }
    }
}
