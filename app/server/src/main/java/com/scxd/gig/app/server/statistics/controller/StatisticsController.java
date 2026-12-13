package com.scxd.gig.app.server.statistics.controller;

import com.scxd.gig.application.response.Response;
import lombok.RequiredArgsConstructor;
import com.scxd.gig.app.server.statistics.dto.StatisticsQuery;
import com.scxd.gig.app.server.statistics.dto.StatisticsSummary;
import com.scxd.gig.app.server.statistics.service.StatisticsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** App 日月摘要和指标下钻入口。 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/app/statistics")
public class StatisticsController {

    private final StatisticsService service;

    /** 查询获准范围内的调试摘要。 */
    @GetMapping("/debug")
    public Response<StatisticsSummary> debug(@ModelAttribute StatisticsQuery query) {
        return Response.success(service.query(true, query));
    }

    /** 查询获准范围内的维修摘要。 */
    @GetMapping("/repair")
    public Response<StatisticsSummary> repair(@ModelAttribute StatisticsQuery query) {
        return Response.success(service.query(false, query));
    }

}
