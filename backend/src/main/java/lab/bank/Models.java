package lab.bank;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class Models {
    private Models() {}
    public record Customer(long id,String name) {}
    public record Account(long id,long customerId,String name,BigDecimal balance,String currency) {}
    public record CustomerRequest(@NotBlank @Size(max=100) String name,
                                  @NotBlank @Size(max=100) String accountName) {}
    public record AccountRequest(@Positive long customerId,@NotBlank @Size(max=100) String name) {}
    public record MoveRequest(@Positive long sourceId,@Positive long targetId,
                              @NotNull @DecimalMin("0.01") @Digits(integer=13,fraction=2) BigDecimal amount,
                              @NotBlank @Size(max=100) String reference,
                              @NotNull UUID requestId, boolean failAfterDebit) {}
    public record Movement(UUID id,long sourceId,long targetId,BigDecimal amount,String kind,String reference,OffsetDateTime createdAt) {}
    public record Audit(long id,String operation,String detail,OffsetDateTime createdAt) {}
    public record ConcurrentRequest(@Positive long sourceId,@Positive long targetId,
                                   @NotNull @DecimalMin("0.01") @Digits(integer=13,fraction=2) BigDecimal amount) {}
}
