package de.leitstellelive.admin;

import de.leitstellelive.users.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Eigene gemerkte Geräte. Die der anderen meldet der Owner auf der Teamseite ab. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/devices")
@Requires(team = true)
class AdminDeviceController {

    private final AdminDevices devices;

    AdminDeviceController(AdminDevices devices) {
        this.devices = devices;
    }

    @GetMapping
    List<AdminDevices.Device> list(@AuthenticationPrincipal SessionUser user, HttpServletRequest request) {
        return devices.of(user.id(), request);
    }

    @DeleteMapping
    void forgetAll(@AuthenticationPrincipal SessionUser user) {
        devices.forget(user, user.id(), null);
    }

    @DeleteMapping("/{id}")
    void forget(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        devices.forget(user, user.id(), id);
    }
}
