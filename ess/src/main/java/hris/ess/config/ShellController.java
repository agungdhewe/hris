package hris.ess.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Controller shell awal untuk merender kerangka Thymeleaf mobile-first ESS.
 * Seluruh konten menu dirender di sisi klien melalui template modular & fetch() JSON.
 */
@Controller
public class ShellController {

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/")
    public String index() {
        return "index";
    }
}
