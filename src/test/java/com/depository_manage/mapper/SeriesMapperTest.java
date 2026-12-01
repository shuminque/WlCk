package com.depository_manage.mapper;

import com.depository_manage.entity.Series;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.Before;
import org.junit.Test;

import java.io.InputStream;
import java.sql.Connection;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.*;

public class SeriesMapperTest {
    private SqlSessionFactory sessionFactory;

    @Before
    public void setUp() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:series_" + UUID.randomUUID()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE series (id INT AUTO_INCREMENT PRIMARY KEY, "
                    + "seriesName VARCHAR(100) NOT NULL, diameter VARCHAR(100))");
            statement.execute("INSERT INTO series (id, seriesName, diameter) "
                    + "VALUES (24, '6001', '单玉小径')");
        }

        Configuration configuration = new Configuration(new Environment("test",
                new JdbcTransactionFactory(), dataSource));
        String resource = "com/depository_manage/mapper/SeriesMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull("Series mapper XML must be on the classpath", input);
            new XMLMapperBuilder(input, configuration, resource,
                    configuration.getSqlFragments()).parse();
        }
        sessionFactory = new SqlSessionFactoryBuilder().build(configuration);
    }

    @Test
    public void insertsWithoutIdAndPreservesExistingSeries() {
        Map<String, Object> values = newSeries("6200", "单玉小径");
        try (SqlSession session = sessionFactory.openSession(true)) {
            SeriesMapper mapper = session.getMapper(SeriesMapper.class);
            assertEquals(Integer.valueOf(1), mapper.insertSeries(values));
            int generatedId = ((Number) values.get("id")).intValue();
            assertTrue("New IDs must follow existing IDs", generatedId > 24);

            List<Series> rows = mapper.findSeriesAll();
            assertEquals(2, rows.size());
            assertTrue(rows.stream().anyMatch(row -> row.getId() == 24
                    && "6001".equals(row.getSeriesName())));
            assertTrue(rows.stream().anyMatch(row -> row.getId() == generatedId
                    && "6200".equals(row.getSeriesName())
                    && "单玉小径".equals(row.getDiameter())));
        }
    }

    @Test
    public void ignoresClientSuppliedIdAndAllowsEmptyCategory() {
        Map<String, Object> values = newSeries("6201", "");
        values.put("id", 24);
        try (SqlSession session = sessionFactory.openSession(true)) {
            SeriesMapper mapper = session.getMapper(SeriesMapper.class);
            assertEquals(Integer.valueOf(1), mapper.insertSeries(values));
            assertTrue(((Number) values.get("id")).intValue() > 24);
            assertEquals(2, mapper.findSeriesAll().size());
        }
    }

    @Test
    public void concurrentInsertsReceiveDifferentIds() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Callable<Integer> insert = () -> {
            try (SqlSession session = sessionFactory.openSession(true)) {
                Map<String, Object> values = newSeries("6301", "");
                session.getMapper(SeriesMapper.class).insertSeries(values);
                return ((Number) values.get("id")).intValue();
            }
        };
        try {
            Future<Integer> first = executor.submit(insert);
            Future<Integer> second = executor.submit(insert);
            assertNotEquals(first.get(), second.get());
            try (SqlSession session = sessionFactory.openSession()) {
                assertEquals(3, session.getMapper(SeriesMapper.class).findSeriesAll().size());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private Map<String, Object> newSeries(String name, String category) {
        Map<String, Object> values = new HashMap<>();
        values.put("seriesName", name);
        values.put("diameter", category);
        return values;
    }
}
