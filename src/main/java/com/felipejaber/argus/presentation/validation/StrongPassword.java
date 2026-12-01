package com.felipejaber.argus.presentation.validation;

import static java.lang.annotation.ElementType.ANNOTATION_TYPE;
import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Regra de senha do Argus, usada no cadastro feito pelo administrador e na troca de senha: de 8 a 72 caracteres
 * (72 é o limite do BCrypt), com letras e números. Cada regra violada vira a própria mensagem de erro.
 */
@NotBlank
@Size(min = 8, max = 72, message = "A senha precisa ter de 8 a 72 caracteres.")
@Pattern(regexp = "^(?=.*\\p{L})(?=.*\\d).*$", message = "A senha precisa ter letras e números.")
@Documented
@Constraint(validatedBy = {})
@Target({FIELD, METHOD, PARAMETER, ANNOTATION_TYPE})
@Retention(RUNTIME)
public @interface StrongPassword {

    String message() default "Senha fora da regra.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
