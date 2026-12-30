package hris.hrms.dashboard.dto;

import java.util.List;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public enum WidgetPriority {
        HIGH,
        LAZY
    }

    public record SummaryCard(
            String key,
            String label,
            String value,
            String tone,
            String subtitle
    ) {
    }

    public record HighlightItem(
            String title,
            String subtitle,
            String status,
            String targetMenu
    ) {
    }

    public record QuickLink(
            String label,
            String menuId
    ) {
    }

    public record DashboardWidgetMeta(
            String widgetKey,
            String title,
            WidgetPriority priority,
            String requiredModule
    ) {
    }

    public record DashboardManifestResponse(
            String roleCode,
            Long activeCompanyId,
            List<DashboardWidgetMeta> widgets
    ) {
    }

    public record DashboardWidgetDataResponse(
            String widgetKey,
            String roleCode,
            Long activeCompanyId,
            String kind,
            List<SummaryCard> cards,
            List<HighlightItem> items,
            List<QuickLink> links
    ) {
        public static DashboardWidgetDataResponse cards(
                String widgetKey, String roleCode, Long activeCompanyId, List<SummaryCard> cards
        ) {
            return new DashboardWidgetDataResponse(widgetKey, roleCode, activeCompanyId, "CARD_GROUP", cards, List.of(), List.of());
        }

        public static DashboardWidgetDataResponse highlights(
                String widgetKey, String roleCode, Long activeCompanyId, List<HighlightItem> items
        ) {
            return new DashboardWidgetDataResponse(widgetKey, roleCode, activeCompanyId, "HIGHLIGHT_LIST", List.of(), items, List.of());
        }

        public static DashboardWidgetDataResponse quickLinks(
                String widgetKey, String roleCode, Long activeCompanyId, List<QuickLink> links
        ) {
            return new DashboardWidgetDataResponse(widgetKey, roleCode, activeCompanyId, "QUICK_LINKS", List.of(), List.of(), links);
        }
    }
}
