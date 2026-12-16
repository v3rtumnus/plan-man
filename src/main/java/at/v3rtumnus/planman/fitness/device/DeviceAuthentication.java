package at.v3rtumnus.planman.fitness.device;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

/** A request of a paired device: the principal is the device's user, the details its id. */
public class DeviceAuthentication extends AbstractAuthenticationToken {

    public static final String ROLE = "FITNESS_DEVICE";

    private final String user;
    private final long deviceId;

    public DeviceAuthentication(String user, long deviceId) {
        super(List.of(new SimpleGrantedAuthority("ROLE_" + ROLE)));
        this.user = user;
        this.deviceId = deviceId;
        setAuthenticated(true);
    }

    public long deviceId() {
        return deviceId;
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Object getPrincipal() {
        return user;
    }

    @Override
    public String getName() {
        return user;
    }
}
