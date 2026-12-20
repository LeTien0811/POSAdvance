package com.posadvance.platform.order.internal.cart.web;

import com.posadvance.platform.order.api.cart.*;
import com.posadvance.platform.order.api.cart.CartContracts.*;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.data.domain.Page;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/carts")
@RequiredArgsConstructor
class CartController {
    private final CartApi carts;

    @ModelAttribute
    public void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @PostMapping
    public View create(@Valid @RequestBody Create command) {
        return carts.create(command);
    }

    @GetMapping("/{id}")
    public View get(@PathVariable UUID id) {
        return carts.get(id);
    }

    @GetMapping
    public Page<Summary> active(@RequestParam String storeId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return carts.active(storeId, page, size);
    }

    @GetMapping("/current")
    public CurrentCart current(@RequestParam String storeId) {
        return carts.current(storeId);
    }

    @PostMapping("/{id}/items")
    public View add(@PathVariable UUID id, @Valid @RequestBody Add command) {
        return carts.add(id, command);
    }

    @PutMapping("/{id}/items/{line}")
    public View quantity(@PathVariable UUID id, @PathVariable UUID line, @Valid @RequestBody Quantity command) {
        return carts.quantity(id, line, command);
    }

    @DeleteMapping("/{id}/items/{line}")
    public View remove(@PathVariable UUID id, @PathVariable UUID line, @RequestParam long expectedVersion) {
        return carts.remove(id, line, expectedVersion);
    }

    @PutMapping("/{id}/customer")
    public View customer(@PathVariable UUID id, @Valid @RequestBody Customer command) {
        return carts.customer(id, command);
    }

    @PostMapping("/{id}/cancel")
    public View cancel(@PathVariable UUID id, @Valid @RequestBody Version command) {
        return carts.cancel(id, command.expectedVersion());
    }

    @PostMapping("/{id}/prepare-checkout")
    public Preparation prepare(@PathVariable UUID id, @Valid @RequestBody Version command) {
        return carts.prepare(id, command.expectedVersion());
    }

    @PostMapping("/{id}/freeze")
    public Frozen freeze(@PathVariable UUID id, @Valid @RequestBody Freeze command) {
        return carts.freeze(id, command.expectedVersion());
    }

    @PostMapping("/{id}/unfreeze")
    public View unfreeze(@PathVariable UUID id, @Valid @RequestBody Unfreeze command) {
        return carts.unfreeze(id, command.expectedVersion());
    }

    @PostMapping("/{id}/checkout")
    public CheckoutResult checkout(@PathVariable UUID id, @Valid @RequestBody Checkout command) {
        return carts.checkout(id, command);
    }

    @PostMapping("/{id}/consume")
    public View consume(@PathVariable UUID id, @Valid @RequestBody Consume command) {
        return carts.consume(id, command);
    }
}
